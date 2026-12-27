package com.guitarscore.app.annotation

import com.guitarscore.app.BundledLibrary
import com.guitarscore.app.LaunchArguments
import com.guitarscore.app.ScoreDocument
import com.guitarscore.app.ScoreDocumentBuilder
import com.guitarscore.app.readBundledAsset
import com.guitarscore.contract.Glyph
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Transform
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * T-0403 批注层纯逻辑测试：锚定/反算/不漂移/编解码/持久化/同步事件/延迟量级。
 * 测试用的 layout 来自真实黄金集（五首内置曲的第一首），不是手造数据。
 */
class AnnotationTest {

    private val document: ScoreDocument by lazy { buildFirstDocument() }
    private val layout: LayoutResult get() = document.layout

    private fun buildFirstDocument(): ScoreDocument {
        val entry = BundledLibrary.entries.first()
        val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
        return ScoreDocumentBuilder.build(entry, bytes)
    }

    private fun firstNotehead(layout: LayoutResult = this.layout): Glyph {
        val page = layout.pages.first()
        for (system in page.systems) {
            system.glyphs.firstOrNull { it.kind == "notehead" && it.event_linear_index != null }?.let { return it }
        }
        error("黄金集第一页第一行没有 notehead")
    }

    private fun assertPointClose(expected: LogicalPoint, actual: LogicalPoint, tolerance: Double = 1e-9) {
        assertTrue(
            abs(expected.x - actual.x) <= tolerance && abs(expected.y - actual.y) <= tolerance,
            "点漂移：expected=$expected actual=$actual (tolerance=$tolerance)",
        )
    }

    @Test
    fun nearest_anchor_resolves_to_itself_and_reproduces_the_logical_point() {
        val notehead = firstNotehead()
        val center = LogicalPoint(notehead.x + notehead.width / 2.0, notehead.y + notehead.height / 2.0)
        val anchored = assertNotNull(AnnotationAnchors.nearest(layout, 0, center))
        val resolved = assertNotNull(AnnotationAnchors.resolve(layout, anchored.anchor))
        assertEquals(anchored.anchor.glyphId, resolved.glyph_id)
        assertEquals(anchored.anchor.systemIndex, layout.pages.first().systems.first { it.glyphs.any { g -> g.glyph_id == resolved.glyph_id } }.system_index)

        // 先「点在字形上选锚点」，再由锚点 + 偏移还原 → 逻辑点必须原样回来。
        val stroke = AnnotationStroke(
            id = 1,
            anchor = anchored.anchor,
            points = listOf(anchored.offset),
        )
        val restored = assertNotNull(AnnotationAnchors.logicalPoints(layout, stroke)).single()
        assertPointClose(center, restored)
    }

    @Test
    fun builder_keeps_stroke_scale_invariant_and_anchor_identity_constant_across_zooms() {
        val notehead = firstNotehead()
        // 以符头附近为起点画一小段折线（逻辑坐标）。
        val logical = listOf(
            LogicalPoint(notehead.x + notehead.width / 2.0, notehead.y + notehead.height / 2.0),
            LogicalPoint(notehead.x + 24.0, notehead.y - 6.0),
            LogicalPoint(notehead.x + 40.0, notehead.y - 20.0),
            LogicalPoint(notehead.x + 58.0, notehead.y - 42.0),
        )
        val transforms = listOf(
            Transform(scale_x = 0.75, scale_y = 0.75, translate_x = 0.0, translate_y = 0.0),
            Transform(scale_x = 1.0, scale_y = 1.0, translate_x = 0.0, translate_y = 0.0),
            Transform(scale_x = 1.25, scale_y = 1.25, translate_x = 0.0, translate_y = 0.0),
            Transform(scale_x = 1.5, scale_y = 1.5, translate_x = -180.0, translate_y = 64.0),
            Transform(scale_x = 2.0, scale_y = 2.0, translate_x = -400.0, translate_y = 120.0),
        )
        var anchorId: String? = null
        var referenceOffsets: List<AnnotationOffset>? = null
        for (xform in transforms) {
            val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = 7)
            // 设备坐标由「逻辑点 × 渲染层 Transform」得到，模拟指针事件在屏幕上的位置。
            val device = logical.map { AnnotationCoordinates.toDevice(xform, it) }
            assertTrue(builder.begin(device[0].x, device[0].y, xform))
            for (point in device.drop(1)) assertTrue(builder.append(point.x, point.y, xform))
            val stroke = assertNotNull(builder.build())
            assertEquals(4, stroke.points.size, "抖动过滤把不同点误删了")
            if (anchorId == null) {
                anchorId = stroke.anchor.glyphId
                referenceOffsets = stroke.points
            } else {
                assertEquals(anchorId, stroke.anchor.glyphId, "同一笔画在不同缩放下换了锚点")
                val expected = referenceOffsets!!
                for (i in expected.indices) {
                    assertTrue(abs(expected[i].dx - stroke.points[i].dx) <= 1e-9)
                    assertTrue(abs(expected[i].dy - stroke.points[i].dy) <= 1e-9)
                }
            }
            // 用当前排版重锚后还原逻辑点：与原始逻辑点误差 ≤1 逻辑像素（契约要求）。
            val restored = assertNotNull(AnnotationAnchors.logicalPoints(layout, stroke))
            assertEquals(logical.size, restored.size)
            for (i in logical.indices) assertPointClose(logical[i], restored[i], tolerance = 1.0)
        }
    }

    @Test
    fun stroke_offsets_are_relative_to_the_anchor_not_the_screen() {
        val notehead = firstNotehead()
        val point = LogicalPoint(notehead.x + notehead.width / 2.0, notehead.y + notehead.height / 2.0)
        val xform = Transform(scale_x = 2.0, scale_y = 2.0, translate_x = 333.0, translate_y = 77.0)
        val device = AnnotationCoordinates.toDevice(xform, point)
        val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = 1)
        assertTrue(builder.begin(device.x, device.y, xform))
        val stroke = assertNotNull(builder.build())
        val anchor = assertNotNull(AnnotationAnchors.resolve(layout, stroke.anchor))
        val offset = stroke.points.single()
        // 存的偏移是「逻辑坐标 - 锚点字形左上角」，数量级在逻辑像素里；
        // 屏幕坐标（几十万的设备像素或带 translate 的数）不可能出现在这里。
        assertEquals(point.x - anchor.x, offset.dx, 1e-9)
        assertEquals(point.y - anchor.y, offset.dy, 1e-9)
        assertTrue(abs(offset.dx) < 100.0 && abs(offset.dy) < 100.0)
    }

    @Test
    fun rebuilding_the_same_score_keeps_the_anchor_and_does_not_drift() {
        val notehead = firstNotehead()
        val point = LogicalPoint(notehead.x + notehead.width / 2.0, notehead.y + notehead.height / 2.0)
        val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = 1)
        assertTrue(builder.begin(point.x, point.y, Transform(1.0, 1.0, 0.0, 0.0)))
        assertTrue(builder.append(point.x + 30.0, point.y - 12.0, Transform(1.0, 1.0, 0.0, 0.0)))
        val stroke = assertNotNull(builder.build())

        // 重新装载同一份 MusicXML：排版结果逐项相同 → 锚点必须还在，逻辑点不漂。
        val reloaded = buildFirstDocument().layout
        val before = assertNotNull(AnnotationAnchors.logicalPoints(layout, stroke))
        val after = assertNotNull(AnnotationAnchors.logicalPoints(reloaded, stroke))
        assertEquals(before.size, after.size)
        for (i in before.indices) assertPointClose(before[i], after[i], tolerance = 1.0)
        val anchorBefore = assertNotNull(AnnotationAnchors.resolve(layout, stroke.anchor))
        val anchorAfter = assertNotNull(AnnotationAnchors.resolve(reloaded, stroke.anchor))
        assertEquals(anchorBefore.glyph_id, anchorAfter.glyph_id)
        assertEquals(anchorBefore.x, anchorAfter.x)
        assertEquals(anchorBefore.y, anchorAfter.y)
    }

    @Test
    fun compound_annotations_are_not_valid_so_they_do_not_overwrite_anything() {
        // 空页 / 重叠字形之外没有锚点的情况：不能构造出「无锚点」的笔画。
        val empty = AnnotationDocument("score-x")
        val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = 1)
        assertFalse(builder.isActive)
        assertNull(builder.build())
        assertNull(AnnotationAnchors.nearest(layout, pageIndex = 999, point = LogicalPoint(10.0, 10.0)))
        assertEquals(empty, AnnotationEditing.undoOnPage(empty, 0))
    }

    @Test
    fun codec_round_trips_all_fields_and_rejects_corrupt_files() {
        val anchor1 = AnnotationAnchor(0, 0, "s0-g12", "notehead", 5)
        val anchor2 = AnnotationAnchor(1, 3, "s3-g7", "fret_number", null)
        val doc = AnnotationDocument(
            scoreId = "sor-op60-no1-c-major",
            strokes = listOf(
                AnnotationStroke(1, anchor1, listOf(AnnotationOffset(-12.5, 4.25), AnnotationOffset(30.0, -22.0))),
                AnnotationStroke(2, anchor2, listOf(AnnotationOffset(0.0, 0.0)), colorArgb = 0xFF2B6CB0, widthLogical = 3.5),
            ),
        )
        val text = AnnotationCodec.encode(doc)
        assertTrue(text.startsWith("MSA1\n"))
        assertEquals(doc, AnnotationCodec.decode(text))

        // 空文档（全清后/从没写过）也能往返。
        val empty = AnnotationDocument("score-x")
        assertEquals(empty, AnnotationCodec.decode(AnnotationCodec.encode(empty)))

        // 坏文件一律返回 null，不抛异常，不返回半截文档。
        assertNull(AnnotationCodec.decode(""))
        assertNull(AnnotationCodec.decode("MSA9\nscore x\n"))
        assertNull(AnnotationCodec.decode("MSA1\nscore\n"))
        val good = AnnotationCodec.encode(doc)
        assertNull(AnnotationCodec.decode(good.replace("stroke 1 0 0", "stroke 1 0")))
        assertNull(AnnotationCodec.decode(good.replace("endstroke", "nope", ignoreCase = false)))
        assertNull(AnnotationCodec.decode(good.replace("p -12.5 4.25", "p -12.5")))
        assertNull(AnnotationCodec.decode("MSA1\nscore s\nstroke 1 0 0 s0-g1 notehead 0 1 2.5 1\np x y\nendstroke\n"))
        val wrongPointCount = good.replace(" 2\np -12.5", " 3\np -12.5")
        assertNull(AnnotationCodec.decode(wrongPointCount))
    }

    @Test
    fun platform_store_saves_loads_and_clears_a_score() {
        val store = platformAnnotationStore()
        val id = "annotation-store-test"
        store.clear(id)
        assertNull(store.load(id))
        val doc = AnnotationDocument(
            scoreId = id,
            strokes = listOf(
                AnnotationStroke(
                    id = 1,
                    anchor = AnnotationAnchor(0, 0, "s0-g1", "notehead", 1),
                    points = listOf(AnnotationOffset(1.0, 2.0), AnnotationOffset(3.0, 4.0)),
                ),
            ),
        )
        assertTrue(store.save(doc))
        assertEquals(doc, store.load(id))
        assertTrue(store.clear(id))
        assertNull(store.load(id))
    }

    @Test
    fun safe_annotation_id_strips_path_separators() {
        assertEquals("a_b_c", safeAnnotationId("a/b\\c"))
        assertEquals(".._.._etc_passwd", safeAnnotationId("../../etc/passwd"))
        assertEquals("_", safeAnnotationId(""))
        assertFalse(safeAnnotationId("../../x").contains("/"))
    }

    @Test
    fun editing_undo_clear_and_ids_are_scoped_per_page() {
        fun stroke(id: Long, page: Int) = AnnotationStroke(
            id = id,
            anchor = AnnotationAnchor(page, page, "s${page}-g1", "notehead", id.toInt()),
            points = listOf(AnnotationOffset(0.0, 0.0)),
        )
        var doc = AnnotationDocument("s")
        doc = AnnotationEditing.addStroke(doc, stroke(1, 0))
        doc = AnnotationEditing.addStroke(doc, stroke(2, 0))
        doc = AnnotationEditing.addStroke(doc, stroke(3, 1))
        assertEquals(4, doc.nextStrokeId())
        assertEquals(2, doc.strokesOnPage(0).size)
        assertEquals(1, doc.strokesOnPage(1).size)

        val undone = AnnotationEditing.undoOnPage(doc, 0)
        assertEquals(listOf(1L, 3L), undone.strokes.map { it.id })
        assertEquals(listOf(3L), AnnotationEditing.clearPage(undone, 0).strokes.map { it.id })
        assertEquals(listOf(1L), AnnotationEditing.clearPage(undone, 1).strokes.map { it.id })
        assertTrue(AnnotationEditing.clearAll(undone).strokes.isEmpty())
        // 撤销本页不会动到另一页，且无笔画时幂等。
        assertEquals(undone, AnnotationEditing.undoOnPage(undone, 2))
    }

    @Test
    fun sync_bridge_delivers_all_four_events_in_both_directions() {
        val bridge = AnnotationSyncBridge()
        val toOverlay = ArrayList<AnnotationSyncEvent>()
        val toViewport = ArrayList<AnnotationSyncEvent>()
        bridge.setOverlayListener { toOverlay.add(it) }
        bridge.setViewportListener { toViewport.add(it) }
        val all = AnnotationSyncEvent.entries.toList()
        assertEquals(4, all.size)
        for (event in all) bridge.notifyFromViewport(event)
        for (event in all) bridge.notifyFromOverlay(event)
        assertEquals(all, toOverlay)
        assertEquals(all, toViewport)
        bridge.setOverlayListener(null)
        bridge.setViewportListener(null)
        bridge.notifyFromViewport(AnnotationSyncEvent.ZOOM)
        bridge.notifyFromOverlay(AnnotationSyncEvent.ZOOM)
        assertEquals(4, toOverlay.size)
        assertEquals(4, toViewport.size)
    }

    @Test
    fun overlay_paths_use_renderer_transform_and_report_lost_anchors() {
        val notehead = firstNotehead()
        val point = LogicalPoint(notehead.x + notehead.width / 2.0, notehead.y + notehead.height / 2.0)
        val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = 1)
        assertTrue(builder.begin(point.x, point.y, Transform(1.0, 1.0, 0.0, 0.0)))
        val good = assertNotNull(builder.build())
        val goodSecond = AnnotationStroke(
            id = 2,
            anchor = good.anchor,
            points = good.points + AnnotationOffset(18.0, -9.0),
        )
        val lost = AnnotationStroke(
            id = 3,
            anchor = AnnotationAnchor(0, 0, "no-such-glyph", "notehead", 99991),
            points = listOf(AnnotationOffset(0.0, 0.0)),
        )
        val xform = Transform(scale_x = 1.5, scale_y = 1.5, translate_x = -20.0, translate_y = 30.0)
        val (paths, summary) = buildAnnotationPaths(layout, listOf(good, goodSecond, lost), 0, xform)
        assertEquals(2, summary.drawnStrokes)
        assertEquals(1, summary.lostAnchors)
        assertEquals(0, summary.skippedOtherPages)
        assertEquals(goodSecond.points.size, paths[1].size)
        val logical = assertNotNull(AnnotationAnchors.logicalPoints(layout, goodSecond))
        for (i in logical.indices) {
            val device = AnnotationCoordinates.toDevice(xform, logical[i])
            assertEquals(device.x, paths[1][i].x, 1e-9)
            assertEquals(device.y, paths[1][i].y, 1e-9)
        }

        // 其它页的笔画不参与本页绘制。
        val otherPage = AnnotationStroke(
            id = 4,
            anchor = AnnotationAnchor(1, layout.pages.getOrNull(1)?.systems?.firstOrNull()?.system_index ?: 999, "s0-g0", "notehead", null),
            points = listOf(AnnotationOffset(0.0, 0.0)),
        )
        val (_, summary2) = buildAnnotationPaths(layout, listOf(otherPage), 0, xform)
        assertEquals(1, summary2.skippedOtherPages)
        assertEquals(0, summary2.drawnStrokes)
    }

    @Test
    fun demo_stroke_is_anchored_and_resolves_on_both_layouts() {
        val demo = assertNotNull(buildDemoStroke(layout))
        assertTrue(demo.points.size >= 2)
        // 符头中心同时落在符头与加线的包围盒里：必须优先锚到符头（两者都带事件序号，按 kind 优先级）。
        assertEquals("notehead", demo.anchor.glyphKind)
        assertNotNull(demo.anchor.glyphEventIndex)
        assertNotNull(AnnotationAnchors.resolve(layout, demo.anchor))
        val before = assertNotNull(AnnotationAnchors.logicalPoints(layout, demo))
        val rebuilt = buildFirstDocument().layout
        val after = assertNotNull(AnnotationAnchors.logicalPoints(rebuilt, demo))
        for (i in before.indices) assertPointClose(before[i], after[i], tolerance = 1.0)
    }

    @Test
    fun launch_arguments_parse_annotation_flags_and_zoom() {
        assertFalse(LaunchArguments.parseAnnotation(emptyList()))
        assertTrue(LaunchArguments.parseAnnotation(listOf("--open", "x", "--annotation")))
        assertTrue(LaunchArguments.parseAnnotationDemo(listOf("--annotation-demo")))
        assertNull(LaunchArguments.parseZoom(listOf("--zoom")))
        assertNull(LaunchArguments.parseZoom(listOf("--zoom", "abc")))
        assertNull(LaunchArguments.parseZoom(listOf("--zoom", "9.0")))
        assertEquals(1.5f, LaunchArguments.parseZoom(listOf("--zoom", "1.5")))
    }

    @Test
    fun input_to_anchor_pipeline_fits_well_inside_the_50ms_budget() {
        // 真实黄金集排版上量一次纯计算管线（不含屏幕扫描/上屏）：
        // 「指针设备坐标 → 逻辑坐标 → 找锚点 → 追加相对偏移 → 成形」。
        val notehead = firstNotehead()
        val start = LogicalPoint(notehead.x + notehead.width / 2.0, notehead.y + notehead.height / 2.0)
        val xform = Transform(scale_x = 1.0, scale_y = 1.0, translate_x = 0.0, translate_y = 0.0)
        val pointsPerStroke = 40
        val strokes = 50
        val mark = TimeSource.Monotonic.markNow()
        var produced = 0
        for (s in 0 until strokes) {
            val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = (s + 1).toLong())
            val device0 = AnnotationCoordinates.toDevice(xform, start)
            builder.begin(device0.x, device0.y, xform)
            for (i in 1 until pointsPerStroke) {
                val p = LogicalPoint(start.x + i * 1.5, start.y + (i % 7) * 1.2)
                val d = AnnotationCoordinates.toDevice(xform, p)
                builder.append(d.x, d.y, xform)
            }
            if (builder.build() != null) produced += 1
        }
        val inputCost = mark.elapsedNow()
        assertEquals(strokes, produced)
        val perPointMs = inputCost.inWholeMicroseconds.toDouble() / 1000.0 / (strokes * pointsPerStroke)

        // 覆盖层一帧：把全部笔画重新解析为设备折线。
        var doc = AnnotationDocument("bench")
        for (s in 0 until strokes) {
            val builder = AnnotationStrokeBuilder(layout, pageIndex = 0, strokeId = (s + 1).toLong())
            val device0 = AnnotationCoordinates.toDevice(xform, start)
            builder.begin(device0.x, device0.y, xform)
            for (i in 1 until pointsPerStroke) {
                val p = LogicalPoint(start.x + i * 1.5, start.y + (i % 7) * 1.2)
                val d = AnnotationCoordinates.toDevice(xform, p)
                builder.append(d.x, d.y, xform)
            }
            builder.build()?.let { doc = AnnotationEditing.addStroke(doc, it) }
        }
        val frameMark = TimeSource.Monotonic.markNow()
        val xform2 = Transform(scale_x = 1.5, scale_y = 1.5, translate_x = -120.0, translate_y = 40.0)
        val (paths, summary) = buildAnnotationPaths(layout, doc.strokes, 0, xform2)
        val frameCost = frameMark.elapsedNow()
        assertEquals(strokes, summary.drawnStrokes)
        assertEquals(strokes, paths.size)
        val frameMs = frameCost.inWholeMicroseconds.toDouble() / 1000.0

        println(
            "annotation bench: input=$perPointMs ms/point (budget 50 ms), " +
                "overlay(frame)=$frameMs ms for $strokes strokes (${strokes * pointsPerStroke} points)",
        )
        // 预算断言留足余量：单点处理 < 2 ms、整页 50 笔重锚 < 16 ms（一帧 60Hz）。
        // 50 ms 的验收口径是「指针事件到墨迹上屏」，屏幕刷新本身占一帧，这里验证纯计算部分远小于一帧。
        assertTrue(perPointMs < 2.0, "输入管线过慢：$perPointMs ms/point")
        assertTrue(frameMs < 16.0, "覆盖层一帧重锚过慢：$frameMs ms")
    }
}
