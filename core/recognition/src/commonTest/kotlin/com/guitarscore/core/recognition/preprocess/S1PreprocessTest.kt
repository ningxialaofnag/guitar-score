package com.guitarscore.core.recognition.preprocess

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Point
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class S1PreprocessTest {
    private val engine = S1PagePreprocessor()

    private fun blank(w: Int, h: Int, value: Int = 255): GrayPage =
        GrayPage(w, h, ByteArray(w * h) { value.toByte() })

    private fun GrayPage.set(x: Int, y: Int, v: Int) {
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] = v.toByte()
    }

    /** 画一条水平（或按斜率倾斜）实心线；坐标系为整页像素。 */
    private fun GrayPage.hline(yAt: (Int) -> Double, x0: Int, x1: Int, thickness: Int = 2, ink: Int = 0) {
        val half = thickness / 2
        for (x in x0..x1) {
            val cy = yAt(x).roundToInt()
            for (t in -half..(thickness - 1 - half)) set(x, cy + t, ink)
        }
    }

    private fun GrayPage.staff(
        top: Int, spacing: Int, x0: Int = 100, x1: Int = 1100,
        slope: Double = 0.0, lines: Int = 5, thickness: Int = 2, ink: Int = 0,
    ) {
        val cx = width / 2.0
        for (k in 0 until lines) {
            val base = top + k * spacing
            hline({ x -> base + slope * (x - cx) }, x0, x1, thickness, ink)
        }
    }

    private fun assertNear(expected: Double, actual: Double, eps: Double, label: String = "") {
        assertTrue(abs(expected - actual) <= eps, "$label expected=$expected actual=$actual eps=$eps")
    }

    @Test fun sha256KnownVectors() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hex("abc".encodeToByteArray()),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hex(ByteArray(0)),
        )
    }

    @Test fun grayPngIsDeterministicAndCarriesPixels() {
        val p = GrayPage(3, 2, byteArrayOf(0, 127, 255.toByte(), 1, 2, 3))
        val a = GrayPng.encode(p)
        val b = GrayPng.encode(p)
        assertTrue(a.contentEquals(b))
        assertEquals(listOf(137, 80, 78, 71, 13, 10, 26, 10), a.take(8).map { it.toInt() and 255 })
        assertEquals(Sha256.hex(a), Sha256.hex(b))
    }

    @Test fun clearTwoStaffPagePassesWithPadAndHashes() {
        val page = blank(1200, 1600)
        page.staff(top = 260, spacing = 16)
        page.staff(top = 900, spacing = 16)
        val before = page.pixels.copyOf()
        val original = "original-file-bytes".encodeToByteArray()
        val out = engine.preprocess(page, originalBytes = original, sourceDpi = 600.0, pageIndex = 2)
        val m = out.manifest
        assertEquals("pass", m.quality.status)
        assertTrue(!m.noStaff)
        assertEquals("p002", m.pageId)
        assertEquals(Sha256.hex(original), m.source.fileHash)
        assertEquals(600.0, m.renderDpi)
        assertEquals(2, m.systems.size)
        assertEquals("p002-s01", m.systems[0].systemId)
        assertEquals("p002-s02", m.systems[1].systemId)
        assertEquals(listOf(1, 2), m.systems.map { it.order })
        assertTrue(m.originalPreserved)
        assertTrue(m.systems.all { abs(it.lineSpacingPx - 16.0) < 1e-6 })
        // 水平页：裁图 = (左padding,上padding) 起始的原始矩形。
        val s = m.systems[0]
        assertNear(72.0, s.transform.offsetX, 1e-6, "offsetX")
        // 线宽 2px 占 y=259..260，裁图上沿 = 259 - 28 = 231。
        assertNear(231.0, s.transform.offsetY, 1e-6, "offsetY")
        assertNear(0.0, s.transform.rotationDeg, 1e-9, "rotation")
        val crop = out.crops.getValue("p002-s01")
        assertEquals(s.cropSizePx, listOf(crop.width, crop.height))
        assertEquals(s.cropSha256, Sha256.hex(out.cropPngs.getValue("p002-s01")))
        assertEquals(s.cropSha256, Sha256.hex(GrayPng.encode(crop)))
        assertEquals("derived/v21-s1-0.2/p002/p002-s01.png", s.cropRef)
        // 五条线都在 padding 内，没有被裁掉；裁图包含整条线和空白 padding。
        for (k in 0 until 5) {
            val cy = 28 + k * 16
            assertTrue(crop[600, cy] < 128, "line $k missing from crop")
        }
        assertTrue(crop[600, 0] > 200)
        assertTrue(crop[600, crop.height - 1] > 200)
        assertTrue(before.contentEquals(page.pixels), "input pixels must stay untouched")
        assertTrue(original.contentEquals("original-file-bytes".encodeToByteArray()))
        // 可复现：同输入同字节同哈希。
        val again = engine.preprocess(page, originalBytes = original, sourceDpi = 600.0, pageIndex = 2)
        assertEquals(out.manifest, again.manifest)
        assertTrue(out.cropPngs.getValue("p002-s01").contentEquals(again.cropPngs.getValue("p002-s01")))
    }

    @Test fun skippedBlankPageIsNotAFailure() {
        val out = engine.preprocess(blank(800, 1200))
        assertEquals("skipped", out.manifest.quality.status)
        assertTrue(out.manifest.noStaff)
        assertTrue(out.manifest.systems.isEmpty())
        assertTrue(out.crops.isEmpty())
        assertTrue(out.manifest.warnings.any { it.contains("未检测到五线谱") })
    }

    @Test fun sharpTextOnlyPageIsNoStaffSkipped() {
        val page = blank(800, 1200)
        // 短横块模拟文字，不形成贯穿 12% 宽度的长谱线。
        for (i in 0 until 12) {
            val y = 120 + i * 60
            for (x in 100..220) for (t in 0..6) page.set(x + (i % 3) * 30, y + t, 0)
        }
        val out = engine.preprocess(page)
        assertEquals("skipped", out.manifest.quality.status)
        assertTrue(out.manifest.noStaff)
    }

    @Test fun darkPageRejected() {
        val out = engine.preprocess(blank(800, 1200, value = 20))
        assertEquals("reject", out.manifest.quality.status)
        assertEquals("fail", out.manifest.quality.checks.first { it.name == "exposure" }.status)
        assertTrue(out.manifest.warnings.any { it.contains("过暗") })
    }

    @Test fun overexposedLowContrastPageRejected() {
        val page = blank(1200, 1600, value = 240)
        page.staff(top = 300, spacing = 16, ink = 214)
        val out = engine.preprocess(page)
        assertEquals("reject", out.manifest.quality.status)
        assertEquals("fail", out.manifest.quality.checks.first { it.name == "contrast" }.status)
        assertTrue(out.manifest.warnings.any { it.contains("对比度不足") || it.contains("过曝") })
    }

    @Test fun blurryLowFrequencyPageRejected() {
        val w = 1200
        val h = 1600
        val p = GrayPage(w, h, ByteArray(w * h) { i ->
            val x = i % w
            ((120 + 100 * sin(x * PI / 600.0)).roundToInt()).toByte()
        })
        val out = engine.preprocess(p)
        assertEquals("reject", out.manifest.quality.status)
        assertEquals("fail", out.manifest.quality.checks.first { it.name == "sharpness" }.status)
        assertTrue(out.manifest.warnings.any { it.contains("模糊") })
    }

    @Test fun lowResolutionRejected() {
        val out = engine.preprocess(blank(320, 480))
        assertEquals("reject", out.manifest.quality.status)
        assertEquals("fail", out.manifest.quality.checks.first { it.name == "resolution" }.status)
    }

    @Test fun sixLineTabOnlyIsSkippedAsNoStaff() {
        val page = blank(1200, 1600)
        page.staff(top = 300, spacing = 16, lines = 6)
        val out = engine.preprocess(page)
        assertEquals("skipped", out.manifest.quality.status)
        assertTrue(out.manifest.noStaff)
        assertTrue(out.manifest.systems.isEmpty())
        assertTrue(out.manifest.warnings.any { it.contains("六线谱") && it.contains("TAB") })
    }

    @Test fun mixedStaffPlusTabKeepsOnlyFiveLineStaff() {
        val page = blank(1200, 1600)
        page.staff(top = 240, spacing = 16, lines = 5)
        page.staff(top = 800, spacing = 16, lines = 6)
        val out = engine.preprocess(page)
        assertEquals("pass", out.manifest.quality.status)
        assertEquals(1, out.manifest.systems.size)
        assertEquals("p000-s01", out.manifest.systems.single().systemId)
        assertNear(240.0, out.manifest.systems.single().transform.offsetY + 28.0, 1.0, "top line")
        assertTrue(out.manifest.warnings.any { it.contains("TAB") })
    }

    @Test fun smallSkewIsEstimatedDeskewedAndMappedBackToOriginal() {
        val angle = 0.4
        val slope = tan(angle * PI / 180.0)
        val page = blank(1200, 1600)
        page.staff(top = 260, spacing = 16, slope = slope)
        val out = engine.preprocess(page)
        val m = out.manifest
        assertEquals("pass", m.quality.status)
        val s = m.systems.single()
        assertNear(angle, s.transform.rotationDeg, 0.03, "estimated rotation")
        val crop = out.crops.getValue(s.systemId)
        // 裁图已去斜：五条线在裁图里应是水平的（固定 x 处 y 基本恒定）。
        fun darkCenter(x: Int): Double {
            var sum = 0.0
            var n = 0
            for (y in 0 until crop.height) if (crop[x, y] < 128) { sum += y; n++ }
            return if (n == 0) -1.0 else sum / n
        }
        assertNear(darkCenter(100), darkCenter(crop.width - 100), 0.8, "deskewed crop center")
        // 仿射回投：裁图中心对应原页上该系统的中心（≈ x=600,y=292）。
        val center = Point(crop.width / 2.0, crop.height / 2.0)
        val pageCenter = PageGeometry.cropToPage(s.transform, center)
        assertNear(600.0, pageCenter.x, 1.5, "center x")
        assertNear(292.0, pageCenter.y, 2.0, "center y")
        val expectedBox = PageGeometry.cropBoxToPage(
            s.transform, BBox(0.0, 0.0, crop.width.toDouble(), crop.height.toDouble()),
        )
        assertEquals(expectedBox, s.bboxInPage)
        assertEquals(s.bboxInPage, PageGeometry.cropBoxToPage(s.transform, BBox(0.0, 0.0, crop.width.toDouble(), crop.height.toDouble())))
    }

    @Test fun skewBeyondMaxIsRejected() {
        val angle = 2.5
        val slope = tan(angle * PI / 180.0)
        val page = blank(1200, 1600)
        page.staff(top = 260, spacing = 16, slope = slope)
        val out = engine.preprocess(page)
        assertEquals("reject", out.manifest.quality.status)
        val deskew = out.manifest.quality.checks.first { it.name == "deskew" }
        assertEquals("fail", deskew.status)
        assertTrue(out.manifest.warnings.any { it.contains("倾斜") })
    }

    @Test fun tooManySystemsRejectedByConfiguredLimit() {
        val page = blank(1200, 1600)
        page.staff(top = 200, spacing = 16)
        page.staff(top = 600, spacing = 16)
        page.staff(top = 1000, spacing = 16)
        val out = engine.preprocess(page, PreprocessConfig(maxSystemsPerPage = 2))
        assertEquals("reject", out.manifest.quality.status)
        assertEquals("fail", out.manifest.quality.checks.first { it.name == "staff_count" }.status)
    }

    @Test fun tabLinesAndFretDigitsStayOutOfSystemCropWhileStaffMarkingsRemain() {
        val page = blank(1200, 1600)
        val staffTop = 260
        val spacing = 16
        val tabTop = 720
        page.staff(top = staffTop, spacing = spacing)
        // 模拟左下括线：从五线谱一直连到 TAB，老逻辑会靠它把下沿一路扩到 TAB。
        for (y in staffTop - 4..1000) for (x in 100..103) page.set(x, y, 0)
        // 五线谱本体的踏板线：与谱表隔了一段空白，但仍属于五线谱要保留的内容。
        for (x in 220..1000) for (y in 430..432) page.set(x, y, 0)
        // 六线 TAB（线距 46，大于五线谱线距上限 40）；顶线上方的品位数字块紧贴顶线。
        page.staff(top = tabTop, spacing = 46, x0 = 100, x1 = 1100, lines = 6)
        for (x0 in intArrayOf(300, 520, 740, 960)) {
            for (y in 692..719) for (x in x0 until x0 + 24) page.set(x, y, 0)
        }
        val out = engine.preprocess(page)
        val m = out.manifest
        assertEquals("pass", m.quality.status)
        assertEquals(1, m.systems.size)
        assertTrue(m.warnings.any { it.contains("TAB") })
        val s = m.systems.single()
        // 下沿 = 踏板线末行 432 + 1 + padding 28 = 461；TAB 顶线 720 与其数字块 692 都被排除。
        assertNear(461.0, s.bboxInPage.y1, 1e-6, "crop bottom")
        assertTrue(s.bboxInPage.y1 <= 692, "fret digits leaked into crop: ${s.bboxInPage}")
        val crop = out.crops.getValue(s.systemId)
        val left = s.transform.offsetX.roundToInt()
        val cropTop = s.transform.offsetY.roundToInt()
        for (y in 430..432) {
            assertTrue(crop[500 - left, y - cropTop] < 128, "pedal marking at y=$y was cut")
        }
        for (y in crop.height - 27 until crop.height) {
            // 左侧括线本身仍保留在裁图里，空白检查跳过括线带。
            for (x in 60 until crop.width step 7) {
                assertTrue(crop[x, y] > 200, "crop bottom is not blank padding at y=$y")
            }
        }
    }

    @Test fun compactTabWithInterruptedTopLineIsNotReportedAsFiveLineStaff() {
        val page = blank(2380, 1200)
        val staffSpacing = 15
        page.staff(top = 180, spacing = staffSpacing, x0 = 100, x1 = 2280)
        // 2380px 路径的 TAB：顶线被品位数字打断成短段，长连续行投影只剩下面五条线。
        val tabTop = 650
        val tabSpacing = 22
        for (start in 100 until 2280 step 80) {
            page.hline({ tabTop.toDouble() }, start, minOf(start + 59, 2280), thickness = 2)
        }
        page.staff(top = tabTop + tabSpacing, spacing = tabSpacing, x0 = 100, x1 = 2280, lines = 5)

        val out = engine.preprocess(page, sourceDpi = 288.0)
        val m = out.manifest
        assertEquals("pass", m.quality.status)
        assertEquals(1, m.systems.size)
        assertNear(staffSpacing.toDouble(), m.systems.single().lineSpacingPx, 1e-6, "real staff spacing")
        assertTrue(m.warnings.any { it.contains("紧凑 TAB 六线证据") }, "compact TAB rejection is recorded")
        assertTrue(out.crops.keys.none { it == "p000-s02" })
    }

    @Test fun fiveLineStaffInsideCompactSpacingRangeIsKeptWithoutSixLineTabEvidence() {
        val page = blank(2380, 1200)
        page.staff(top = 260, spacing = 20, x0 = 100, x1 = 2280)

        val out = engine.preprocess(page, sourceDpi = 288.0)
        val m = out.manifest
        assertEquals("pass", m.quality.status)
        assertEquals(1, m.systems.size)
        assertNear(20.0, m.systems.single().lineSpacingPx, 1e-6, "five-line staff spacing")
        assertTrue(m.warnings.none { it.contains("紧凑 TAB 六线证据") })
    }

    @Test fun paramsVersionAndThresholdChangeAreRecorded() {
        val page = blank(1200, 1600)
        page.staff(top = 260, spacing = 16)
        val a = engine.preprocess(page).manifest
        val b = engine.preprocess(page, PreprocessConfig(inkThreshold = 170)).manifest
        val sa = a.stageVersions.first { it.name == "s1-page-geometry" }
        val sb = b.stageVersions.first { it.name == "s1-page-geometry" }
        assertEquals("v21-s1-0.2", sa.version)
        assertEquals(64, sa.paramsHash!!.length)
        assertNotEquals(sa.paramsHash, sb.paramsHash)
        val c = engine.preprocess(page, PreprocessConfig(preprocessVersion = "v21-s1-0.2-test")).manifest
        assertEquals("v21-s1-0.2-test", c.preprocessVersion)
        assertTrue(c.systems.single().cropRef.contains("v21-s1-0.2-test"))
        assertTrue(a.stageVersions.all { it.paramsHash == null || Regex("^[0-9a-f]{64}$").matches(it.paramsHash) })
    }

    @Test fun offsetPageIndexUsesThreeDigitPageAndSystemIds() {
        val page = blank(1200, 1600)
        page.staff(top = 260, spacing = 16)
        page.staff(top = 900, spacing = 16)
        val m = engine.preprocess(page, pageIndex = 12).manifest
        assertEquals("p012", m.pageId)
        assertEquals(listOf("p012-s01", "p012-s02"), m.systems.map { it.systemId })
        assertTrue(m.systems.all { Regex("^p[0-9]{3}-s[0-9]{2}$").matches(it.systemId) })
        assertTrue(m.systems.all { Regex("^[0-9a-f]{64}$").matches(it.cropSha256) })
    }

    @Test fun paddingKeepsLedgerNotesAndStemsAboveAndBelowStaff() {
        val page = blank(1200, 1600)
        val top = 320
        val spacing = 16
        page.staff(top = top, spacing = spacing)
        // 谱表上方两条加线附近的符头 + 连接谱表的符干。
        page.set(595, 300, 0); page.set(597, 300, 0); page.set(599, 300, 0)
        for (x in 590..616) for (t in 0..1) page.set(x, top - 2 * spacing + t, 0)
        for (y in 286..top) { page.set(604, y, 0); page.set(605, y, 0) }
        for (y in 286..295) for (x in 597..606) page.set(x, y, 0)
        // 谱表下方两条加线附近的符头 + 符干。
        val bottomLine = top + 4 * spacing
        for (x in 590..616) for (t in 0..1) page.set(x, bottomLine + 2 * spacing + t, 0)
        for (y in bottomLine..bottomLine + 2 * spacing + 8) { page.set(604, y, 0); page.set(605, y, 0) }
        for (y in bottomLine + 2 * spacing + 4..bottomLine + 2 * spacing + 13) {
            for (x in 597..606) page.set(x, y, 0)
        }
        val out = engine.preprocess(page)
        val s = out.manifest.systems.single()
        val crop = out.crops.getValue(s.systemId)
        val left = s.transform.offsetX.roundToInt()
        val cropTop = s.transform.offsetY.roundToInt()
        // 高/低符头中心及加线都在裁图里，且没有被当作 padding 裁掉。
        assertTrue(cropTop <= 286, "cropTop=$cropTop cut high note")
        assertTrue(cropTop + crop.height >= bottomLine + 2 * spacing + 15, "crop bottom cut low note")
        for ((px, py) in listOf(600 to 290, 600 to bottomLine + 2 * spacing + 7, 600 to bottomLine + 2 * spacing + 9)) {
            val cx = px - left
            val cy = py - cropTop
            assertTrue(cx in 0 until crop.width && cy in 0 until crop.height, "ledger point ($px,$py) outside crop")
            assertTrue(crop[cx, cy] < 128, "ledger/note pixel ($px,$py) missing in crop")
        }
        // 上下最外墨迹之外仍留了至少 26px 的空白缓冲（去斜取整误差内）。
        var topInk = crop.height
        var bottomInk = -1
        for (y in 0 until crop.height) {
            var ink = false
            for (x in 0 until crop.width) {
                if (crop[x, y] < 128) { ink = true; break }
            }
            if (ink) { if (y < topInk) topInk = y; if (y > bottomInk) bottomInk = y }
        }
        assertTrue(topInk >= 24, "top buffer only $topInk")
        assertTrue(crop.height - 1 - bottomInk >= 24, "bottom buffer only ${crop.height - 1 - bottomInk}")
    }

    @Test fun separateDynamicsContextBandNeverChangesTheDetectorCrop() {
        val page = blank(2380, 1400)
        page.staff(top = 180, spacing = 15, x0 = 100, x1 = 2280)
        // A staff-domain marking row below the staff, far enough to be cut by
        // the old continuous-ink extension (like a printed dynamics row).
        for (y in 300..318) for (x in 200..248) page.set(x, y, 0)
        // Compact TAB six-line structure (spacing 22) far below.
        page.staff(top = 600, spacing = 22, x0 = 100, x1 = 2280, lines = 6)
        val out = engine.preprocess(page, sourceDpi = 288.0)
        val m = out.manifest
        assertEquals("pass", m.quality.status)
        val s = m.systems.single()
        // Detector crop keeps the old boundary and does not contain the marking.
        assertTrue(s.bboxInPage.y1 < 300, "detector crop unexpectedly grew: ${s.bboxInPage}")
        val context = out.dynamicsContextPngs[s.systemId]
        assertNotNull(context)
        assertTrue(context.isNotEmpty())
        assertEquals(0x89.toByte(), context[0])
        // PNG IHDR height (big-endian at bytes 20..23): the separate band starts
        // right below the old crop and stops before the compact TAB top line 600.
        val contextHeight = ((context[20].toInt() and 255) shl 24) or
            ((context[21].toInt() and 255) shl 16) or
            ((context[22].toInt() and 255) shl 8) or (context[23].toInt() and 255)
        val contextBottom = s.bboxInPage.y1.toInt() + contextHeight
        assertEquals(347, contextBottom)
        assertTrue(contextBottom <= 600, "TAB top leaked into the dynamics context band")
        assertEquals(1, out.dynamicsContextPngs.size)
    }


    @Test fun separateFingerContextBandDoesNotChangeDetectorCropOrInput() {
        val without = blank(2380, 1400).also { it.staff(180, 15, x0 = 100, x1 = 2280) }
        val with = blank(2380, 1400).also { page ->
            page.staff(180, 15, x0 = 100, x1 = 2280)
            // Isolated small finger-row ink far above the staff; old crop must
            // stop before it (continuous-ink extension has a blank gap).
            for (y in 100 until 114) for (x in 200 until 236) page.set(x, y, 0)
        }
        val baseline = engine.preprocess(without, sourceDpi = 288.0)
        val out = engine.preprocess(with, sourceDpi = 288.0)
        val s = out.manifest.systems.single()
        val b = baseline.manifest.systems.single()
        assertEquals(b.bboxInPage, s.bboxInPage)
        assertTrue(
            out.cropPngs[s.systemId]!!.contentEquals(baseline.cropPngs[b.systemId]!!),
            "top finger context must not alter detector crop bytes",
        )
        assertTrue(s.bboxInPage.y0 > 114, "detector crop should remain below the isolated finger row")
        val band = out.fingerContextPngs[s.systemId]
        assertNotNull(band)
        assertEquals(0x89.toByte(), band[0])
        val bandHeight = ((band[20].toInt() and 255) shl 24) or
            ((band[21].toInt() and 255) shl 16) or
            ((band[22].toInt() and 255) shl 8) or (band[23].toInt() and 255)
        assertEquals(75, bandHeight, "band is five 15px line spacings above the crop")
        assertEquals(s.bboxInPage.y0.toInt() - 75, s.bboxInPage.y0.toInt() - bandHeight)
        assertTrue(baseline.fingerContextPngs.isNotEmpty())
    }

    @Test fun separateExpressionContextBandIsTallerAndDoesNotChangeExistingOutputs() {
        val without = blank(2380, 1400).also { it.staff(280, 15, x0 = 100, x1 = 2280) }
        val with = blank(2380, 1400).also { page ->
            page.staff(280, 15, x0 = 100, x1 = 2280)
            // Isolated expression-like ink in the whitespace above the crop, outside the
            // 5-spacing finger band: only the new 16-spacing expression band should see it.
            for (y in 40 until 64) for (x in 200 until 480) page.set(x, y, 0)
        }
        val baseline = engine.preprocess(without, sourceDpi = 288.0)
        val out = engine.preprocess(with, sourceDpi = 288.0)
        val s = out.manifest.systems.single()
        val b = baseline.manifest.systems.single()
        assertEquals(b.bboxInPage, s.bboxInPage)
        assertTrue(out.cropPngs[s.systemId]!!.contentEquals(baseline.cropPngs[b.systemId]!!))
        assertTrue(out.fingerContextPngs[s.systemId]!!.contentEquals(baseline.fingerContextPngs[b.systemId]!!))
        val band = out.expressionContextPngs[s.systemId]
        assertNotNull(band)
        assertEquals(0x89.toByte(), band[0])
        val bandHeight = ((band[20].toInt() and 255) shl 24) or
            ((band[21].toInt() and 255) shl 16) or
            ((band[22].toInt() and 255) shl 8) or (band[23].toInt() and 255)
        val expectedHeight = minOf(s.bboxInPage.y0.toInt(), 16 * 15)
        assertEquals(expectedHeight, bandHeight, "expression band is the capped 16-spacing above-crop band")
        val fingerHeight = ((out.fingerContextPngs[s.systemId]!![20].toInt() and 255) shl 24) or
            ((out.fingerContextPngs[s.systemId]!![21].toInt() and 255) shl 16) or
            ((out.fingerContextPngs[s.systemId]!![22].toInt() and 255) shl 8) or
            (out.fingerContextPngs[s.systemId]!![23].toInt() and 255)
        assertTrue(bandHeight >= fingerHeight, "expression band must not be shorter than the finger band")
    }

}
