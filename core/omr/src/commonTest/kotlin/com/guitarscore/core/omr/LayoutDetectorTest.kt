package com.guitarscore.core.omr

import com.guitarscore.contract.ImageFormat
import com.guitarscore.contract.RasterPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutDetectorTest {

    // ── 测试用绘图工具 ──────────────────────────────────────────────────────

    private fun whitePage(width: Int, height: Int): GrayImage =
        GrayImage(width, height, ByteArray(width * height) { WHITE })

    private fun fillRect(image: GrayImage, left: Int, top: Int, right: Int, bottom: Int, value: Byte) {
        for (y in top until bottom) {
            for (x in left until right) image.pixels[y * image.width + x] = value
        }
    }

    /** 画一组水平线（每组 lines 条，顶部在 topRowY，组内线距 pitch，线厚 thickness，横向从 left 到 right）。 */
    private fun drawStaff(
        image: GrayImage,
        topRowY: Int,
        lines: Int,
        pitch: Int,
        thickness: Int = 2,
        left: Int = 24,
        right: Int = image.width - 24,
    ) {
        for (i in 0 until lines) {
            val y0 = topRowY + i * pitch
            fillRect(image, left, y0, right, y0 + thickness, BLACK)
        }
    }

    // ── 正常版面 ────────────────────────────────────────────────────────────

    @Test
    fun notationAndTabAreSeparatedAndClassified() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10) // 五线谱，线距 10
        drawStaff(page, topRowY = 160, lines = 6, pitch = 13) // 六线 TAB，线距 13

        val layout = detectPageLayout(page)

        assertEquals(640, layout.pageWidth)
        assertEquals(480, layout.pageHeight)
        assertEquals(
            listOf(StaffKind.NOTATION, StaffKind.TAB),
            layout.systems.map { it.kind },
            "上五线谱、下 TAB 应各归一类（警告：${layout.warnings}）",
        )
        assertEquals(listOf(5, 6), layout.systems.map { it.lineCount })
        assertEquals(1, layout.notationSystems().size)
        assertEquals(1, layout.tabSystems().size)
        assertTrue(layout.unknownSystems().isEmpty())
        assertTrue(layout.warnings.isEmpty(), "正常页不应有降级警告：${layout.warnings}")
        // 五线谱线距 10，TAB 线距 13
        assertEquals(10.0, layout.systems[0].linePitchPx, 1e-9)
        assertEquals(13.0, layout.systems[1].linePitchPx, 1e-9)
        // 系统性编号按从上到下连续
        assertEquals(listOf(0, 1), layout.systems.map { it.index })
    }

    @Test
    fun fourNotationTabsLikeSyntheticSample() {
        // 合成样例页：4 组「五线谱 + TAB」，五线谱线距 11、TAB 线距 13，组间留白。
        val page = whitePage(1240, 1754)
        var y = 240
        repeat(4) {
            drawStaff(page, topRowY = y, lines = 5, pitch = 11)
            drawStaff(page, topRowY = y + 118, lines = 6, pitch = 13)
            y += 300
        }

        val layout = detectPageLayout(page)

        assertEquals(8, layout.systems.size)
        assertEquals(4, layout.notationSystems().size)
        assertEquals(4, layout.tabSystems().size)
        // 严格交替：五线谱、TAB、五线谱、TAB……
        assertEquals(
            List(8) { if (it % 2 == 0) StaffKind.NOTATION else StaffKind.TAB },
            layout.systems.map { it.kind },
        )
        assertBandsPartitioned(layout, page)
    }

    @Test
    fun pianoGrandStaffIsTwoNotationSystems() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        drawStaff(page, topRowY = 160, lines = 5, pitch = 10)

        val layout = detectPageLayout(page)

        assertEquals(2, layout.systems.size)
        assertTrue(layout.systems.all { it.kind == StaffKind.NOTATION })
        assertTrue(layout.tabSystems().isEmpty())
        assertBandsPartitioned(layout, page)
    }

    @Test
    fun tabOnlySystem() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 6, pitch = 13)

        val layout = detectPageLayout(page)

        assertEquals(1, layout.systems.size)
        assertEquals(StaffKind.TAB, layout.systems.single().kind)
        assertEquals(6, layout.systems.single().lineCount)
    }

    @Test
    fun fourLineGroupIsUnknownAndNotSentToNotationEngine() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 4, pitch = 10)

        val layout = detectPageLayout(page)

        assertEquals(1, layout.systems.size)
        assertEquals(StaffKind.UNKNOWN, layout.systems.single().kind)
        assertTrue(layout.notationSystems().isEmpty(), "线数不是 5 的组不能送五线谱引擎")
        assertTrue(layout.warnings.any { it.startsWith("unknown_systems:") }, "警告：${layout.warnings}")
    }

    @Test
    fun brokenStaffLinesStillDetected() {
        // 模拟符头 / TAB 品位数字把谱线盖断：每条线被切出若干 8px 的亮断口（≤ 断口容忍 10px）。
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        for (gapStart in listOf(100, 200, 300, 400, 500)) {
            fillRect(page, gapStart, 58, gapStart + 8, 110, WHITE)
        }

        val layout = detectPageLayout(page)

        assertEquals(1, layout.systems.size)
        assertEquals(StaffKind.NOTATION, layout.systems.single().kind)
        assertEquals(5, layout.systems.single().lineCount)
    }

    @Test
    fun bandsDoNotOverlapAndStayInsidePage() {
        // 上下系统挨得很近，外扩后本会重叠；中线裁开后必须不重叠且都在页内。
        val page = whitePage(640, 400)
        drawStaff(page, topRowY = 40, lines = 5, pitch = 10, thickness = 1)
        drawStaff(page, topRowY = 100, lines = 6, pitch = 13, thickness = 1)

        val layout = detectPageLayout(page)

        assertEquals(2, layout.systems.size)
        assertBandsPartitioned(layout, page)
        val first = layout.systems[0]
        val second = layout.systems[1]
        assertTrue(first.band.bottom <= second.band.top, "内容带重叠：${first.band} vs ${second.band}")
        // 带必须包含自己的谱线
        assertTrue(first.band.top <= first.topLineY && first.band.bottom > first.bottomLineY)
        assertTrue(second.band.top <= second.topLineY && second.band.bottom > second.bottomLineY)
    }

    @Test
    fun bandCropContainsOnlyItsSystem() {
        val page = whitePage(1240, 1754)
        var y = 240
        repeat(4) {
            drawStaff(page, topRowY = y, lines = 5, pitch = 11)
            drawStaff(page, topRowY = y + 118, lines = 6, pitch = 13)
            y += 300
        }
        val layout = detectPageLayout(page)

        val firstNotation = layout.notationSystems().first()
        val crop = page.crop(firstNotation.band)
        assertEquals(firstNotation.band.width, crop.width)
        assertEquals(firstNotation.band.height, crop.height)
        // 裁出来的系统只有 5 条线，不会带上 TAB 的线
        val reDetected = detectPageLayout(crop)
        assertEquals(1, reDetected.systems.size, "裁剪块应只含一个系统：${reDetected.systems.map { it.lineCount }}")
        assertEquals(5, reDetected.systems.single().lineCount)

        val firstTab = layout.tabSystems().first()
        val tabCrop = page.crop(firstTab.band)
        val tabReDetected = detectPageLayout(tabCrop)
        assertEquals(1, tabReDetected.systems.size)
        assertEquals(6, tabReDetected.systems.single().lineCount)
    }

    // ── 边界输入：不崩、不误检 ──────────────────────────────────────────────

    @Test
    fun blankPageReturnsNoSystemsWithWarning() {
        val layout = detectPageLayout(whitePage(320, 240))

        assertTrue(layout.systems.isEmpty())
        assertEquals(listOf("no_staff_lines"), layout.warnings)
        assertTrue(layout.notationSystems().isEmpty() && layout.tabSystems().isEmpty())
    }

    @Test
    fun blackPageDoesNotCrashAndReturnsNoSystems() {
        val page = GrayImage(320, 240, ByteArray(320 * 240) { BLACK })

        val layout = detectPageLayout(page)

        assertTrue(layout.systems.isEmpty())
        assertEquals(listOf("no_staff_lines"), layout.warnings)
    }

    @Test
    fun emptyAndTinyPagesReturnTooSmall() {
        val empty = detectPageLayout(GrayImage.empty())
        assertEquals(0, empty.pageWidth)
        assertTrue(empty.systems.isEmpty())
        assertEquals(listOf("image_too_small"), empty.warnings)

        val tiny = detectPageLayout(whitePage(8, 8))
        assertTrue(tiny.systems.isEmpty())
        assertEquals(listOf("image_too_small"), tiny.warnings)
    }

    @Test
    fun thickHorizontalBandIsRejected() {
        // 整条 31px 粗黑带：像黑边/扫描阴影，不是谱线，必须被厚度上限挡掉。
        val page = whitePage(320, 240)
        fillRect(page, 20, 100, 300, 131, BLACK)

        val layout = detectPageLayout(page)

        assertTrue(layout.systems.isEmpty())
        assertEquals(listOf("no_staff_lines"), layout.warnings)
    }

    @Test
    fun singleLineIsNotASystem() {
        val page = whitePage(320, 240)
        drawStaff(page, topRowY = 100, lines = 1, pitch = 10)

        val layout = detectPageLayout(page)

        assertTrue(layout.systems.isEmpty())
        assertTrue(layout.warnings.contains("no_staff_systems"), "警告：${layout.warnings}")
    }

    @Test
    fun deterministicNoiseDoesNotCreateSystems() {
        // 确定性伪随机噪点（无任何长水平结构），不应被当成谱线/系统。
        val width = 320
        val height = 240
        val pixels = ByteArray(width * height)
        var seed = 0x12345678L
        for (i in pixels.indices) {
            seed = (seed * 1103515245L + 12345L) and 0x7FFFFFFFL
            pixels[i] = (seed shr 16).toByte()
        }

        val layout = detectPageLayout(GrayImage(width, height, pixels))

        assertTrue(layout.systems.isEmpty(), "噪点页误检出系统：${layout.systems.map { it.lineCount }}")
        assertTrue(layout.notationSystems().isEmpty() && layout.tabSystems().isEmpty())
    }

    @Test
    fun detectionIsDeterministic() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        drawStaff(page, topRowY = 160, lines = 6, pitch = 13)

        val first = detectPageLayout(page)
        val second = detectPageLayout(page)

        assertEquals(first, second)
    }

    // ── 契约对接与 GrayImage ────────────────────────────────────────────────

    // ── 短行尾系统与横向范围守卫（T-0008 语料实测 p02/p03 暴露） ──────────────

    @Test
    fun shortFinalSystemIsDetected() {
        // 行尾短系统：只占页宽约 21%（> 0.15 阈值但 < 旧 0.30 阈值），必须检出。
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 50, lines = 5, pitch = 10, left = 24, right = 616)
        drawStaff(page, topRowY = 200, lines = 5, pitch = 10, left = 24, right = 156)

        val layout = detectPageLayout(page)

        assertEquals(
            listOf(StaffKind.NOTATION, StaffKind.NOTATION),
            layout.systems.map { it.kind },
            "短行尾系统应被检出（警告：${layout.warnings}）",
        )
        assertEquals(listOf(5, 5), layout.systems.map { it.lineCount })
    }

    @Test
    fun thickScaledStaffLinesAreAccepted() {
        // 小图放大到 3.675M 像素后的情形：行高 1200，1 px 谱线被插值成 ~10+ 行。
        // 厚度上限按页高比例放宽（1200×0.02=24），不能把谱线全丢成 no_staff_lines。
        val page = whitePage(1200, 1200)
        drawStaff(page, topRowY = 200, lines = 5, pitch = 30, thickness = 12, left = 100, right = 1100)

        val layout = detectPageLayout(page)

        assertEquals(listOf(StaffKind.NOTATION), layout.systems.map { it.kind }, "警告：${layout.warnings}")
        assertEquals(listOf(5), layout.systems.map { it.lineCount })
    }

    @Test
    fun farFullWidthBorderLineDoesNotTurnNotationIntoTab() {
        // T-0008 oldbook p11/p15 实测：退化页顶部一条远离谱表、但与谱线等宽的页边线，
        // 与 5 线谱被分成一组后凑成 6 线，整组被误判成 TAB，TAB 涂白后五线谱整页消失。
        val page = whitePage(640, 480)
        fillRect(page, 24, 10, 616, 12, BLACK)
        drawStaff(page, topRowY = 100, lines = 5, pitch = 10, left = 24, right = 616)

        val layout = detectPageLayout(page)

        assertEquals(
            listOf(StaffKind.NOTATION),
            layout.systems.map { it.kind },
            "远离谱表的等宽页边线应被丢弃，不能把五线谱变成 TAB（警告：${layout.warnings}）",
        )
        assertEquals(listOf(5), layout.systems.map { it.lineCount })
    }

    @Test
    fun shortHorizontalLineDoesNotJoinStaff() {
        // 谱线上方/下方接近的短横线（符梁、文字下划线、TAB 上方短线）不应并入谱线组：
        // 横向范围与组内中位范围差超过 extentTolerancePitches×线距。
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10, left = 40, right = 600)
        fillRect(page, 200, 110, 400, 112, BLACK)

        val layout = detectPageLayout(page)

        assertEquals(listOf(StaffKind.NOTATION), layout.systems.map { it.kind }, "警告：${layout.warnings}")
        assertEquals(listOf(5), layout.systems.map { it.lineCount })
    }

    @Test
    fun lineExtendedByInstrumentLabelStaysInStaff() {
        // GAPS g02/g10 首行实测：乐器名 "Steel Guitar" 正好压在谱表中间那条线上，
        // 把该行的横向范围向左接长了几百像素（远超 extentTolerancePitches×线距）。
        // 这是「同一谱线更长」而不是另一条短横线，整组 5 线必须保留；早期对称的
        // 左右端差检查会把这条线踢出组，5 线被拆成 2+1+2 三个碎片丢掉。
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10, left = 100, right = 600)
        // 中间线（第三行）向左侧延伸出一条和线同厚的横条（模拟贴着线的一行乐器名）。
        fillRect(page, 20, 80, 100, 82, BLACK)

        val layout = detectPageLayout(page)

        assertEquals(
            listOf(StaffKind.NOTATION),
            layout.systems.map { it.kind },
            "被乐器名接长的中间线应留在组里（警告：${layout.warnings}）",
        )
        assertEquals(listOf(5), layout.systems.map { it.lineCount })
    }

    @Test
    fun splitTopStaffLineRowIsMergedBeforeGrouping() {
        // 真实出版谱 doc02-p0030/doc09-p0037 实测：顶线被行扫描拆成「全宽一行 + 3 px 下方的
        // 右侧短行」；不合并时短行会单独成组，后面的谱线再被「比短行长太多」挡掉，5 线谱
        // 只剩 4 线判成 UNKNOWN。合并时保留较宽那行的范围与 y。
        val page = whitePage(640, 480)
        fillRect(page, 24, 96, 616, 98, BLACK) // 顶线：y=96..97 全宽
        fillRect(page, 400, 99, 616, 101, BLACK) // 顶线的右侧短行：y=99..100
        drawStaff(page, topRowY = 109, lines = 4, pitch = 10) // 其余四条谱线

        val layout = detectPageLayout(page)

        assertEquals(
            listOf(StaffKind.NOTATION),
            layout.systems.map { it.kind },
            "顶线被拆成两行时仍应合成一个 5 线谱（警告：${layout.warnings}）",
        )
        assertEquals(listOf(5), layout.systems.map { it.lineCount })
    }

    @Test
    fun shortBeamAboveStaffDoesNotStealTheTopStaffLine() {
        // GAPS g07/g11/g19 实测：谱表上方符梁的某些行也是「候选谱线」（宽度 ~15–23% 页宽）。
        // 当最后一根符梁候选与顶线之间只隔 12.5 px 时，旧代码按「单线条组 pitch=gap」
        // 让全宽顶线并进 334 px 宽的符梁组；符梁组 2 条被丢、顶线也被带走，5 线谱剩 4 线
        // 判成 UNKNOWN，整行指法/右手字母都识别不到。
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 100, lines = 5, pitch = 10, left = 40, right = 600)
        // 谱表上方一根短横条（符梁），比页宽短得多，但过了 minLineSpanFraction=0.15。
        fillRect(page, 300, 89, 500, 91, BLACK)

        val layout = detectPageLayout(page)

        assertEquals(
            listOf(StaffKind.NOTATION),
            layout.systems.map { it.kind },
            "短符梁不能把顶线带走（警告：${layout.warnings}）",
        )
        assertEquals(listOf(5), layout.systems.map { it.lineCount })
    }

    @Test
    fun gray8RasterPageConvertsAndDetects() {
        val page = whitePage(640, 480)
        drawStaff(page, topRowY = 60, lines = 5, pitch = 10)
        drawStaff(page, topRowY = 160, lines = 6, pitch = 13)

        val raster = RasterPage(
            page_id = "p1",
            width_px = 640,
            height_px = 480,
            dpi = 150,
            format = ImageFormat.GRAY8,
            bytes = page.pixels,
        )

        val layout = detectPageLayout(GrayImage.fromRasterPage(raster))

        assertEquals(listOf(StaffKind.NOTATION, StaffKind.TAB), layout.systems.map { it.kind })
    }

    @Test
    fun nonGray8RasterPageIsRejectedWithClearMessage() {
        val raster = RasterPage(
            page_id = "p1",
            width_px = 2,
            height_px = 2,
            dpi = 150,
            format = ImageFormat.PNG,
            bytes = byteArrayOf(1, 2, 3),
        )

        val error = assertFailsWith<IllegalArgumentException> { GrayImage.fromRasterPage(raster) }
        assertTrue(error.message!!.contains("GRAY8"))
    }

    @Test
    fun grayImageValidatesSizeAndCropBounds() {
        assertFailsWith<IllegalArgumentException> { GrayImage(2, 2, ByteArray(3)) }
        assertFailsWith<IllegalArgumentException> { GrayImage(-1, 2, ByteArray(0)) }

        val image = GrayImage(4, 3, ByteArray(12) { i -> (i * 10).toByte() })
        val crop = image.crop(PixelRect(1, 1, 3, 3))
        assertEquals(2, crop.width)
        assertEquals(2, crop.height)
        assertEquals(listOf(50, 60, 90, 100), listOf(0, 1, 2, 3).map { crop.luminance(it % 2, it / 2) })
        assertFailsWith<IllegalArgumentException> { image.crop(PixelRect(0, 0, 5, 3)) }
        assertFailsWith<IllegalArgumentException> { image.crop(PixelRect(2, 2, 2, 3)) }
        assertFailsWith<IllegalArgumentException> { image.luminance(4, 0) }
        assertTrue(PixelRect(0, 0, 0, 0).isEmpty)
    }

    // ── 断言辅助 ────────────────────────────────────────────────────────────

    private fun assertBandsPartitioned(layout: PageLayout, page: GrayImage) {
        assertTrue(layout.systems.isNotEmpty())
        for (system in layout.systems) {
            val band = system.band
            assertFalse(band.isEmpty, "系统 ${system.index} 的内容带为空")
            assertTrue(band.left >= 0 && band.right <= page.width, "带横向越界：$band")
            assertTrue(band.top >= 0 && band.bottom <= page.height, "带纵向越界：$band")
            assertTrue(band.top <= system.topLineY, "带上沿低于首条线：$band / ${system.topLineY}")
            assertTrue(band.bottom > system.bottomLineY, "带下沿高于末条线：$band / ${system.bottomLineY}")
        }
        for (i in 0 until layout.systems.size - 1) {
            val prev = layout.systems[i].band
            val next = layout.systems[i + 1].band
            assertTrue(prev.bottom <= next.top, "系统 $i 与 ${i + 1} 的带重叠：$prev vs $next")
        }
    }

    private companion object {
        val WHITE: Byte = 255.toByte()
        val BLACK: Byte = 0.toByte()
    }
}
