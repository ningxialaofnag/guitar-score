package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.GrayImageRotator
import com.guitarscore.core.omr.OmrFingeringDetector
import com.guitarscore.core.omr.OmrRightHandFingeringDetector
import com.guitarscore.core.omr.OmrUncircledFingerDetector
import com.guitarscore.core.omr.PageLayout
import com.guitarscore.core.omr.PixelRect
import com.guitarscore.core.omr.StaffKind
import com.guitarscore.core.omr.StaffLine
import com.guitarscore.core.omr.StaffSystem
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * homr 管线里的手指法候选检测（T-0507 第 21 批修复）：
 *
 * 斜页上必须先去倾斜再做版面/字形检测；候选坐标要转回原图，否则校对页无法正确叠加。
 * 之前的接线直接对原图 detectPageLayout，斜页得到 0 个系统，右手字母整类丢失。
 */
class HomrFingeringCandidatesTest {

    // Times New Roman 38 pt 的 m 栅格（与 OmrRightHandFingeringTest 同形）。
    private val glyphM = arrayOf(
        "....##....####......####.....", "..####..#######...########...", "######.##...####.##....###...",
        "...####......#####.....####..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "..#####......####......#####.", ".########..########..########",
    )

    private val digit5 = arrayOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###.")
    private val digit2 = arrayOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####")

    private fun page(
        glyphLeft: Int,
        glyphTop: Int,
        circledFiveAt: Pair<Int, Int>? = null,
        uncircledDigitAt: Pair<Int, Int>? = null,
    ): GrayImage {
        val w = 640
        val h = 480
        val px = ByteArray(w * h) { 255.toByte() }
        fun ink(x: Int, y: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = 0
        }
        for (line in 0 until 5) {
            val y = 200 + line * 20
            for (x in 40 until 600) {
                ink(x, y)
                ink(x, y + 1)
            }
        }
        for (gy in glyphM.indices) for (gx in glyphM[gy].indices) {
            if (glyphM[gy][gx] == '#') ink(glyphLeft + gx, glyphTop + gy)
        }
        if (circledFiveAt != null) {
            val (cx, cy) = circledFiveAt
            val r = 14
            for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
                val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                if (d <= r * r && d >= (r - 2) * (r - 2)) ink(x, y)
            }
            val scale = 2
            val top = cy - 7 * scale / 2
            val left = cx - 5 * scale / 2
            for (gy in digit5.indices) for (gx in digit5[gy].indices) {
                if (digit5[gy][gx] != '#') continue
                for (sy in 0 until scale) for (sx in 0 until scale) ink(left + gx * scale + sx, top + gy * scale + sy)
            }
        }
        if (uncircledDigitAt != null) {
            val (left, top) = uncircledDigitAt
            val scale = 4
            for (gy in digit2.indices) for (gx in digit2[gy].indices) {
                if (digit2[gy][gx] != '#') continue
                for (sy in 0 until scale) for (sx in 0 until scale) ink(left + gx * scale + sx, top + gy * scale + sy)
            }
        }
        return GrayImage(w, h, px)
    }

    private fun layout(): PageLayout = PageLayout(
        pageWidth = 640,
        pageHeight = 480,
        systems = listOf(
            StaffSystem(
                index = 0,
                kind = StaffKind.NOTATION,
                lines = (0 until 5).map { StaffLine(200.0 + it * 20.0, 1) },
                linePitchPx = 20.0,
                band = PixelRect(0, 0, 640, 480),
            ),
        ),
        warnings = emptyList(),
    )

    @Test
    fun skewedPageIsDeskewedDetectedAndMappedBackToOriginalCoordinates() {
        // 先在未倾斜的页面上直接用已知版面拿到候选，作为坐标基准。
        val upright = page(300, 120)
        val expected = OmrRightHandFingeringDetector().detect(upright, layout())
        assertEquals(1, expected.size, "未倾斜页应只检出一个 m：$expected")
        assertEquals("m", expected.single().letter)

        // 整页旋转 1.5° 模拟扫描/拍摄斜页；候选检测必须仍能找到字母，且坐标回到原图位置。
        val skewed = GrayImageRotator.rotate(upright, 1.5)
        val result = detectFingeringCandidates(
            skewed,
            OmrFingeringDetector(),
            OmrRightHandFingeringDetector(),
        )
        val found = result.rightHandFingerings.singleOrNull { it.letter == "m" }
        assertNotNull(found, "斜页去倾斜后应仍检出 m：${result.rightHandFingerings}")
        val distance = hypot(found.centerX - expected.single().centerX, found.centerY - expected.single().centerY)
        assertTrue(distance <= 3.0, "映射回原图后的中心应落在字母上（偏差 $distance px）：$found")
        assertTrue(found.centerY < 200.0, "m 应在谱表上方：${found.centerY}")
        assertEquals(0, found.systemIndex, "系统编号应来自去倾斜后的版面")
        assertTrue(
            result.layout?.systems?.any { it.kind == StaffKind.NOTATION } == true,
            "去倾斜后的版面应含五线谱系统",
        )
        assertTrue(
            found.bbox.left >= 0 && found.bbox.right <= 640 && found.bbox.top >= 0 && found.bbox.bottom <= 480,
            "映射后的包围盒应仍在页面内：${found.bbox}",
        )
        // 偏差不应是单纯未映射：原图位置与旋转后位置差好几个像素时才能区分。
        assertTrue(
            abs(found.centerX - 300.0) < 40.0 && abs(found.centerY - 120.0) < 40.0,
            "候选应回到字母附近（原图左上角 300,120）：$found",
        )
    }

    @Test
    fun uprightPageDoesNotGetRotatedOrShifted() {
        val upright = page(300, 120)
        val direct = OmrRightHandFingeringDetector().detect(upright, layout()).single()
        val result = detectFingeringCandidates(
            upright,
            null,
            OmrRightHandFingeringDetector(),
        )
        val found = result.rightHandFingerings.single()
        assertEquals(direct.letter, found.letter)
        assertTrue(
            hypot(found.centerX - direct.centerX, found.centerY - direct.centerY) <= 1.0,
            "未倾斜页不应平移：direct=$direct found=$found",
        )
        assertEquals(direct.bbox, found.bbox)
    }

    @Test
    fun uncircledDigitIsDetectedAndMappedBackOnSkewedPage() {
        // 第 29 批：未圈左手数字 0–4 同样要先去倾斜再检测，并把候选坐标映射回原图。
        val upright = page(300, 120, uncircledDigitAt = 420 to 100)
        val base = OmrUncircledFingerDetector().detect(upright, layout())
        val direct = base.singleOrNull { it.finger == 2 }
        assertNotNull(direct, "未倾斜页应检出一个 2：$base")
        assertEquals(0, direct.systemIndex)
        assertTrue(direct.centerY < 200.0, "候选应在谱表上方：${direct.centerY}")

        val skewed = GrayImageRotator.rotate(upright, 1.5)
        val result = detectFingeringCandidates(
            skewed,
            OmrFingeringDetector(),
            OmrRightHandFingeringDetector(),
            OmrUncircledFingerDetector(),
        )
        val found = result.uncircledFingers.singleOrNull { it.finger == 2 }
        assertNotNull(found, "斜页去倾斜后应仍检出 2：${result.uncircledFingers}")
        assertEquals(0, found.systemIndex, "系统编号应来自去倾斜后的版面")
        val distance = hypot(found.centerX - 430.0, found.centerY - 114.0)
        assertTrue(distance <= 8.0, "映射回原图后应落在数字附近（偏差 $distance px）：$found")
        assertTrue(
            found.bbox.left >= 0 && found.bbox.right <= 640 && found.bbox.top >= 0 && found.bbox.bottom <= 480,
            "映射后的包围盒应仍在页面内：${found.bbox}",
        )
    }

    @Test
    fun circledStringNumberIsDetectedAndMappedBackOnSkewedPage() {
        // 第 28 批：圈内 ⑤ 是弦号通道；斜页去倾斜后仍应检出并映射回原图。
        val upright = page(300, 120, circledFiveAt = 480 to 350)
        val base = OmrFingeringDetector().detectCircled(upright, layout())
        assertTrue(base.fingerings.isEmpty(), "⑤ 不应进左手 1–4 通道：${base.fingerings}")
        val direct = base.stringNumbers.singleOrNull { it.stringNumber == 5 }
        assertNotNull(direct, "未倾斜页应检出一个 ⑤：${base.stringNumbers}")
        assertTrue(direct.confidence >= OmrFingeringDetector().config.minDigitConfidence, "置信度：${direct.confidence}")
        assertEquals(0, direct.systemIndex)

        val skewed = GrayImageRotator.rotate(upright, 1.5)
        val result = detectFingeringCandidates(skewed, OmrFingeringDetector(), OmrRightHandFingeringDetector())
        val found = result.stringNumbers.singleOrNull { it.stringNumber == 5 }
        assertNotNull(found, "斜页去倾斜后应仍检出 ⑤：${result.stringNumbers}")
        // 候选坐标是在**倾斜后的输入图**里的位置：把直立页上的圈心按去倾斜的逆映射
        // 旋转回倾斜图，再与检出的中心比较（与 HomrPipeline 的 DeskewMapping 同一公式）。
        val angle = 1.5 * kotlin.math.PI / 180.0
        val pcx = (640 - 1) / 2.0
        val pcy = (480 - 1) / 2.0
        val ddx = direct.centerX - pcx
        val ddy = direct.centerY - pcy
        val expectedX = pcx + ddx * kotlin.math.cos(angle) - ddy * kotlin.math.sin(angle)
        val expectedY = pcy + ddx * kotlin.math.sin(angle) + ddy * kotlin.math.cos(angle)
        val distance = hypot(found.centerX - expectedX, found.centerY - expectedY)
        assertTrue(distance <= 3.0, "映射回原图后的中心应落在圈号上（偏差 $distance px）：$found")
        assertEquals(0, found.systemIndex, "系统编号应来自去倾斜后的版面")
        assertTrue(
            found.bbox.left >= 0 && found.bbox.right <= 640 && found.bbox.top >= 0 && found.bbox.bottom <= 480,
            "映射后的包围盒应仍在页面内：${found.bbox}",
        )
    }
}
