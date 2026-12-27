package com.guitarscore.core.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 右手字母候选识别（T-0507 第 21 批）：合成页面上的 p/i/m/a、带点 i 的点合并、
 * 数字/实心符头/无点竖笔不误报，以及横向最近挂接。
 *
 * 字形点阵取自 Times New Roman 38 pt 的低分辨率栅格（与真实页上的印刷字形同形），
 * 这样既不依赖平台字体库，也能覆盖模板分类与尺寸/笔画门限。
 */
class OmrRightHandFingeringTest {

    private class Canvas(val w: Int, val h: Int) {
        val px = ByteArray(w * h) { 255.toByte() }

        fun ink(x: Int, y: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = 0
        }

        fun glyph(left: Int, top: Int, rows: Array<String>) {
            for (gy in rows.indices) for (gx in rows[gy].indices) {
                if (rows[gy][gx] == '#') ink(left + gx, top + gy)
            }
        }

        fun scaled(left: Int, top: Int, rows: Array<String>, scale: Int) {
            for (gy in rows.indices) for (gx in rows[gy].indices) {
                if (rows[gy][gx] != '#') continue
                for (sy in 0 until scale) for (sx in 0 until scale) {
                    ink(left + gx * scale + sx, top + gy * scale + sy)
                }
            }
        }

        fun hLine(x0: Int, x1: Int, y: Int) {
            for (x in x0..x1) ink(x, y)
        }

        fun ring(cx: Int, cy: Int, rOuter: Int, stroke: Int) {
            for (y in cy - rOuter - 1..cy + rOuter + 1) {
                for (x in cx - rOuter - 1..cx + rOuter + 1) {
                    val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                    val rOut = rOuter.toDouble()
                    val rIn = (rOuter - stroke).toDouble()
                    if (d <= rOut * rOut && d >= rIn * rIn) ink(x, y)
                }
            }
        }

        fun image() = GrayImage(w, h, px)
    }

    // Times New Roman 38 pt 的 p / i / m / a 栅格（pitch=20 px 时高度约 0.9–1.35× 线距）。
    private val glyphP = arrayOf(
        "....##...#####....", ".#####..#######...", "######.#....####..", "...####......####.",
        "...###.......####.", "...###........###.", "...###........####", "...###........####",
        "...###........####", "...###........####", "...###........####", "...###........###.",
        "...###........###.", "...###........###.", "...###.......###..", "...####......##...",
        "...#####....##....", "...###.######.....", "...###............", "...###............",
        "...###............", "...###............", "...###............", "...###............",
        "..#####...........", "#########.........",
    )

    private val glyphI = arrayOf(
        "...###...", "...###...", "...###...", ".........", ".........", ".........",
        ".........", ".........", ".........", "....##...", ".#####...", "######...",
        "...###...", "...###...", "...###...", "...###...", "...###...", "...###...",
        "...###...", "...###...", "...###...", "...###...", "...###...", "...###...",
        "...###...", "..#####..", "#########",
    )

    private val glyphM = arrayOf(
        "....##....####......####.....", "..####..#######...########...", "######.##...####.##....###...",
        "...####......#####.....####..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "...###.......####.......###..", "...###.......####.......###..",
        "...###.......####.......###..", "..#####......####......#####.", ".########..########..########",
    )

    private val glyphA = arrayOf(
        "....######......", "..###...####....", "..##.....###....", ".###......###...",
        ".###......###...", "..##......###...", ".........####...", "......###.###...",
        "....###...###...", "...##.....###...", ".###......###...", ".###......###...",
        "####......###...", "####......###...", "####.....####...", ".####...#####..#",
        ".#######..#####.", "..#####....###..",
    )

    // 5×7 手绘数字 2 / 1（放大 3 倍后与字母同高），用来验证数字不会被当字母。
    private val digit2 = arrayOf(
        ".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####",
    )
    private val digit1 = arrayOf(
        "..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.",
    )
    private val bareIStem = arrayOf(
        "....##...", ".#####...", "######...", "...###...", "...###...", "...###...",
        "...###...", "...###...", "...###...", "...###...", "...###...", "...###...",
        "...###...", "...###...", "...###...", "..#####..", "#########",
    )

    // 真实粗体圈号数字 6 / 2 的内孔字形点阵（取自本机抽样页的内孔墨迹，只保留字形像素）。
    // 它们在 20×12 字母模板下会分别被认成 a（0.54 / 0.51），必须靠 5×7 数字复核拒绝。
    private val boldCircledSix = arrayOf(
        ".....###########..", ".....###########..", "...#############..", "...####.....######",
        "..#####.....######", "#####.............", ".####.............", "############......",
        "#############.....", "###############...", "################..", "################..",
        "#####.......######", "#####.......######", "#####.......######", "#####.......######",
        "#####.......######", "#####.......######", "..###.......######", "..###.......######",
        "...#############..", "...#############..", ".....##########...",
    )
    private val boldCircledTwo = arrayOf(
        ".....######......", "...##########....", "..############...", ".#####....#####..",
        "######.....#####.", "#####......#####.", ".####......#####.", "...........#####.",
        "...........#####.", "..........######.", "..........#####..", "........####.....",
        ".......#####.....", "......#####......", ".....#####.......", "....###..........",
        "...###.........##", ".####..........##", "####..........###", "####.........####",
        "#################", "#################", "#################", "#################",
        ".##........###.#.",
    )

    private fun staffLayout(w: Int, h: Int, pitch: Double = 20.0): PageLayout = PageLayout(
        pageWidth = w,
        pageHeight = h,
        systems = listOf(
            StaffSystem(
                index = 0,
                kind = StaffKind.NOTATION,
                lines = (0 until 5).map { StaffLine(y = 120.0 + it * pitch, thickness = 1) },
                linePitchPx = pitch,
                band = PixelRect(0, 0, w, h),
            ),
        ),
        warnings = emptyList(),
    )

    private fun blob(x: Double, y: Double) = OmrBlob(
        id = 0,
        channel = OmrSegChannel.NOTEHEAD,
        rect = PixelRect((x - 3).toInt(), (y - 3).toInt(), (x + 3).toInt(), (y + 3).toInt()),
        area = 20,
        centroidX = x,
        centroidY = y,
        meanProbability = 0.9,
        peakProbability = 0.95f,
    )

    private fun note(x: Double, y: Double = 140.0) = OmrNotatedNote(
        notehead = OmrNotehead(blob(x, y), systemIndex = 0, staffStep = 0),
        measureIndex = 0,
        pitch = null,
        soundingMidi = null,
    )

    private fun staffCanvas(): Canvas {
        val c = Canvas(300, 260)
        for (y in 120..200 step 20) c.hLine(0, 299, y)
        return c
    }

    @Test
    fun detectsPimaLettersAboveAndBelowStaff() {
        val c = staffCanvas()
        c.glyph(40, 62, glyphM)
        c.glyph(90, 51, glyphI)
        c.glyph(130, 60, glyphA)
        c.glyph(175, 52, glyphP)
        c.glyph(40, 210, glyphP)
        c.glyph(95, 218, glyphA)

        val layout = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        val result = detector.detect(c.image(), layout)
        assertEquals(6, result.size, "应在上/下两侧各检出 3 个字母：$result")
        val expected = listOf(
            Triple("m", 54.0, true), Triple("i", 94.0, true), Triple("a", 138.0, true), Triple("p", 184.0, true),
            Triple("p", 49.0, false), Triple("a", 103.0, false),
        )
        for ((letter, cx, above) in expected) {
            val hit = result.minByOrNull { kotlin.math.abs(it.centerX - cx) }
            assertTrue(hit != null && kotlin.math.abs(hit.centerX - cx) <= 3.0, "x≈$cx 应有候选：$result")
            assertEquals(letter, hit.letter, "x≈$cx 应识别为 $letter")
            if (above) assertTrue(hit.centerY < 120.0, "x≈$cx 应在谱表上方：${hit.centerY}")
            else assertTrue(hit.centerY > 200.0, "x≈$cx 应在谱表下方：${hit.centerY}")
            assertTrue(hit.confidence >= detector.config.minLetterConfidence, "置信度应过门限：${hit.confidence}")
            assertNull(hit.noteIndex, "纯 detect 不挂接音符")
            assertTrue(hit.bbox.left >= 0 && hit.bbox.right <= 300 && hit.bbox.top >= 0 && hit.bbox.bottom <= 260)
        }
    }

    @Test
    fun rejectsDigitsSolidBlobsAndUndottedStem() {
        val c = staffCanvas()
        c.scaled(40, 60, digit2, 3)         // 数字 2：分类为拒绝类
        c.scaled(90, 60, digit1, 3)         // 数字 1
        c.glyph(150, 60, bareIStem)         // 没有点的竖笔：不是 i
        // 实心符头（18×13 椭圆）：笔画太粗，应被平均笔画深度门限排除
        for (y in 0 until 13) for (x in 0 until 18) {
            val nx = (x - 8.5) / 9.0
            val ny = (y - 6.0) / 6.5
            if (nx * nx + ny * ny <= 1.0) c.ink(200 + x, 60 + y)
        }
        val detector = OmrRightHandFingeringDetector()
        val result = detector.detect(c.image(), staffLayout(300, 260))
        assertTrue(result.isEmpty(), "数字、实心符头与无点竖笔都不应产出右手字母：$result")
    }

    @Test
    fun rejectsLettersThatArePartOfAnAdjacentWord() {
        // 第 34 批：速度/表情文字（Andante mosso、con expresion、Brillante 等）里的
        // a/i/m/p 与真指法字母同形；同一排里紧跟别的字母的字形按词语拒绝，孤立字母保留。
        val c = staffCanvas()
        c.glyph(40, 62, glyphP)
        c.glyph(63, 70, glyphA) // p 与 a 间隙 5 px ≈ 0.25 倍线距，同一排词内字母
        c.glyph(150, 62, glyphM) // 孤立字母
        val layout = staffLayout(300, 260)
        val result = OmrRightHandFingeringDetector().detect(c.image(), layout)
        assertEquals(
            listOf("m"),
            result.map { it.letter },
            "词内紧邻的 p/a 应整组拒绝，孤立 m 保留：$result",
        )
    }

    @Test
    fun detectsCircledLettersAndSuppressesUncircledDuplicates() {
        val c = staffCanvas()
        // 谱表上方四个圈内字母（圈外半径 22、笔画 2、内半径 20；线距 20 → 圈径约 2.2 × 线距）。
        // 字形的 (中心, 左上角) 按各自的点阵尺寸摆放，保证字形不碰圈。
        c.ring(50, 70, 22, 2); c.glyph(35, 61, glyphM)
        c.ring(100, 70, 22, 2); c.glyph(95, 56, glyphI)
        c.ring(150, 70, 22, 2); c.glyph(142, 61, glyphA)
        c.ring(200, 70, 22, 2); c.glyph(191, 57, glyphP)
        val layout = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        val result = detector.detect(c.image(), layout)
        assertEquals(4, result.size, "应只产出 4 个圈内字母、不重复产出环内字形：$result")
        val expected = listOf("m" to 50.0, "i" to 100.0, "a" to 150.0, "p" to 200.0)
        for ((letter, cx) in expected) {
            val hit = result.minByOrNull { kotlin.math.abs(it.centerX - cx) }
            assertTrue(hit != null && kotlin.math.abs(hit.centerX - cx) <= 1.5, "x≈$cx 应有候选：$result")
            assertEquals(letter, hit.letter, "x≈$cx 应识别为 $letter：$result")
            assertTrue(hit.circled, "x≈$cx 应标记为圈内字母：$result")
            assertEquals(70.0, hit.centerY, 1.5)
            assertTrue(hit.confidence >= detector.config.minCircledLetterConfidence)
        }
        // 关掉圈内字母开关时，不能把圈内字形报成「未圈」字母。
        val off = OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(detectCircledLetters = false))
        assertTrue(off.detect(c.image(), layout).none { it.circled }, "关闭时不应有 circled 候选")
    }

    @Test
    fun circledDigitsAndEmptyRingsAreNotRightHandLetters() {
        val c = staffCanvas()
        c.ring(50, 70, 22, 2); c.scaled(45, 63, digit1, 2)   // 圈内 1：枚举里的拒绝类
        c.ring(100, 70, 22, 2); c.scaled(93, 59, digit2, 3)  // 圈内 2
        c.ring(150, 70, 22, 2)                               // 空圈
        c.ring(200, 70, 22, 2); c.scaled(197, 66, digit1, 1) // 圈内小点/竖笔
        val result = OmrRightHandFingeringDetector().detect(c.image(), staffLayout(300, 260))
        assertTrue(result.isEmpty(), "圈内数字、空圈、圈内小竖笔都不应产出右手字母：$result")
    }

    @Test
    fun circledLetterTouchingStaffLineIsStillDetected() {
        val c = staffCanvas()
        // 圈外沿正好压在谱表最上线（y=120）上：圆圈与谱线连成大连通域，但内孔仍封闭。
        c.ring(150, 98, 22, 2); c.glyph(142, 89, glyphA)
        val layout = staffLayout(300, 260)
        val result = OmrRightHandFingeringDetector().detect(c.image(), layout)
        val hit = result.singleOrNull { it.circled }
        assertTrue(hit != null, "沾谱线的圈内 a 应被检出：$result")
        assertEquals("a", hit.letter)
        assertEquals(0, hit.systemIndex)
    }

    @Test
    fun digitVetoRejectsBoldCircledDigitsThatResembleALetter() {
        val c = staffCanvas()
        c.ring(50, 70, 22, 2); c.glyph(41, 59, boldCircledSix)
        c.ring(120, 70, 22, 2); c.glyph(112, 58, boldCircledTwo)
        val layout = staffLayout(300, 260)
        // 把圈内字母阈值放到 0.45 时，这两个字形在 20×12 字母模板下会得到 a 0.54 / 0.51；
        // 5×7 数字复核（6 得 0.69、2 类得 0.55）应把它们按数字拒绝。
        val loose = OmrRightHandFingeringDetector(
            OmrRightHandFingeringConfig(minCircledLetterConfidence = 0.45),
        )
        val result = loose.detect(c.image(), layout)
        assertTrue(result.isEmpty(), "圈内粗体数字 6/2 不应被认成字母：$result")
    }

    @Test
    fun detectsLettersTouchingBeamOutsideStaff() {
        val c = staffCanvas()
        // 谱表上方的符梁：4 行厚、110 px 长。a 的右侧笔画（x=42）与符梁左端在第 70..73 行
        // 重叠，与符梁连成一个大连通域；擦掉符梁后字形本身基本完好。
        for (y in 70..73) c.hLine(42, 160, y)
        c.glyph(30, 62, glyphA)
        val layout = staffLayout(300, 260)
        val result = OmrRightHandFingeringDetector().detect(c.image(), layout)
        assertTrue(result.any { it.letter == "a" }, "贴符梁的 a 应被检出（字形未削、按默认阈值）：$result")

        val off = OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(detachBeamRuns = false))
        val without = off.detect(c.image(), layout)
        assertTrue(
            without.none { it.letter == "a" },
            "关掉符梁擦除时贴符梁字母应与符梁合成大连通域而漏检：$without",
        )
    }

    @Test
    fun croppedBeamLettersNeedLowerDetachedThreshold() {
        val c = staffCanvas()
        // m 的底行、i 的竖笔底端正好落在符梁顶行（y=79）：被擦掉接触行后字高变矮，
        // 顶部行比对分数低于默认 0.54；调低 minDetachedLetterConfidence 可召回，但假阳性会增多。
        for (y in 79..82) c.hLine(30, 140, y)
        c.glyph(40, 62, glyphM)
        c.glyph(110, 53, glyphI)
        val layout = staffLayout(300, 260)
        val strict = OmrRightHandFingeringDetector().detect(c.image(), layout)
        assertTrue(
            strict.none { it.letter == "m" || it.letter == "i" },
            "默认阈值下被削掉接触行的字形分数不够：$strict",
        )
        val loose = OmrRightHandFingeringDetector(
            OmrRightHandFingeringConfig(minDetachedLetterConfidence = 0.45),
        ).detect(c.image(), layout)
        assertTrue(loose.any { it.letter == "m" }, "调低被削阈值后 m 应可检出：$loose")
        assertTrue(loose.any { it.letter == "i" }, "调低被削阈值后 i 应可检出：$loose")
    }

    @Test
    fun beamThresholdMustExceedLedgerLineWidth() {
        for (bad in listOf(0.0, 1.0, 1.75)) {
            assertFailsWith<IllegalArgumentException>("beamRunLengthPitches=$bad 应被拒绝") {
                OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(beamRunLengthPitches = bad))
            }
        }
        OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(beamRunLengthPitches = 1.76))
    }

    @Test
    fun detectsLetterTouchingStemOutsideStaff() {
        val c = staffCanvas()
        // 谱表上方一根符干（3 px 宽、78 行高 ≈ 3.9×线距）；a 的右侧笔画（x=45..46）与符干重叠，
        // 不擦符干时整个连通域高约 4×线距而被尺寸门限丢掉。
        for (y in 40..117) for (x in 45..47) c.ink(x, y)
        c.glyph(30, 62, glyphA)
        val layout = staffLayout(300, 260)
        val result = OmrRightHandFingeringDetector().detect(c.image(), layout)
        assertTrue(result.any { it.letter == "a" }, "贴符干的 a 应被检出：$result")
        assertTrue(
            result.all { it.letter == "a" && it.centerY < 120.0 },
            "符干擦除不应顺带产出别的候选：$result",
        )

        val off = OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(detachStemRuns = false))
        val without = off.detect(c.image(), layout)
        assertTrue(
            without.none { it.letter == "a" },
            "关掉符干擦除时贴符干字母应与符干合成大连通域而漏检：$without",
        )
    }

    @Test
    fun stemEraseKeepsOwnIStrokeAndDot() {
        val c = staffCanvas()
        c.glyph(90, 51, glyphI)
        val layout = staffLayout(300, 260)
        val on = OmrRightHandFingeringDetector().detect(c.image(), layout)
        assertEquals(1, on.size, "i 自己的竖笔（约 0.9×线距）不应被当符干擦掉：$on")
        assertEquals("i", on.single().letter)
        val off = OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(detachStemRuns = false))
        assertEquals(1, off.detect(c.image(), layout).size, "关掉符干擦除时 i 仍应检出")
    }

    @Test
    fun dottedStemAloneIsNotAnIAfterStemErase() {
        val c = staffCanvas()
        // 谱表上方的符干 + 顶端断奏点：擦掉符干后只剩一个小点，不应被拼成字母 i。
        for (y in 59..117) for (x in 100..103) c.ink(x, y)
        for (y in 55..58) for (x in 100..103) c.ink(x, y)
        val result = OmrRightHandFingeringDetector().detect(c.image(), staffLayout(300, 260))
        assertTrue(result.none { it.letter == "i" }, "符干+点号不应被当成 i：$result")
        assertTrue(result.isEmpty(), "符干+点号擦除后不应产出任何候选：$result")
    }

    @Test
    fun stemThresholdMustExceedLetterHeight() {
        for (bad in listOf(0.0, 1.0, 1.5, 1.99)) {
            assertFailsWith<IllegalArgumentException>("stemRunLengthPitches=$bad 应被拒绝") {
                OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(stemRunLengthPitches = bad))
            }
        }
        OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(stemRunLengthPitches = 2.0))
        assertFailsWith<IllegalArgumentException>("stemRunMaxWidthPitches=0 应被拒绝") {
            OmrRightHandFingeringDetector(OmrRightHandFingeringConfig(stemRunMaxWidthPitches = 0.0))
        }
    }

    @Test
    fun singleRowLongRunIsNotTreatedAsBeam() {
        val c = staffCanvas()
        c.glyph(40, 62, glyphM)
        // 单独一行长横线穿过字形（类似斜体文字的连笔）：不是符梁（符梁至少 3 行厚），不应被擦除。
        c.hLine(20, 120, 77)
        val result = OmrRightHandFingeringDetector().detect(c.image(), staffLayout(300, 260))
        assertTrue(result.none { it.letter == "m" }, "单行长行程不应被当符梁擦掉后把字形切成候选：$result")
    }

    @Test
    fun rejectsNarrowTallDottedStemTouchingBeam() {
        val c = staffCanvas()
        // 符干（4 px 宽、30 行高）顶上有一个点号（断奏点/附点），底端贴符梁：
        // 擦掉符梁后呈「又窄又高带点」的形状，容易被模板认成 i，应被贴梁 i 的尺寸规则排除。
        for (y in 90..93) c.hLine(20, 160, y)
        for (y in 60..89) for (x in 100..103) c.ink(x, y)
        for (y in 54..57) for (x in 100..103) c.ink(x, y)
        val result = OmrRightHandFingeringDetector().detect(c.image(), staffLayout(300, 260))
        assertTrue(result.none { it.letter == "i" }, "符干+点号不应被当成贴梁的 i：$result")
    }

    @Test
    fun beamEndResidueAboveStemIsNotAnIDot() {
        val c = staffCanvas()
        // 符梁（4 行厚）下方残留一个 4×4 小块（符梁端头/擦除残角），再下面是一根独立的符干：
        // 残角不应被当成 i 的点把符干拼成字母 i。
        for (y in 50..53) c.hLine(20, 160, y)
        for (y in 55..57) for (x in 100..103) c.ink(x, y)   // 残角（紧贴符梁下方）
        for (y in 59..88) for (x in 100..103) c.ink(x, y)   // 符干，顶端与残角隔 2 px
        val result = OmrRightHandFingeringDetector().detect(c.image(), staffLayout(300, 260))
        assertTrue(result.none { it.letter == "i" }, "符梁残角不应被当成 i 的点：$result")
    }

    @Test
    fun thickStaffLineIsNotErasedAndDetachedToFormLetter() {
        val c = Canvas(300, 260)
        for (y in 120..200 step 20) for (dy in -1..1) c.hLine(0, 299, y + dy)
        // 字形最低一行贴着最上面一条谱线（墨迹 119..121 行）：应保持与谱线连通而不被切成字母。
        c.glyph(40, 102, glyphM)
        val layout = PageLayout(
            300, 260,
            listOf(
                StaffSystem(
                    index = 0,
                    kind = StaffKind.NOTATION,
                    lines = (0 until 5).map { StaffLine(y = 120.0 + it * 20.0, thickness = 3) },
                    linePitchPx = 20.0,
                    band = PixelRect(0, 0, 300, 260),
                ),
            ),
            emptyList(),
        )
        val result = OmrRightHandFingeringDetector().detect(c.image(), layout)
        assertTrue(result.none { it.letter == "m" }, "谱线自身的最外行不应被当长行程擦掉而切出假字母：$result")
    }

    @Test
    fun attachesToNearestNoteOutsideStaff() {
        val c = staffCanvas()
        c.glyph(50, 62, glyphM)
        c.glyph(170, 210, glyphP)
        val layout = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        val notes = listOf(note(67.0), note(180.0))
        val result = detector.detectForReading(c.image(), layout, notes)
        assertEquals(2, result.size)
        val above = result.first { it.centerY < 120.0 }
        val below = result.first { it.centerY > 200.0 }
        assertEquals("m", above.letter)
        assertEquals(0, above.noteIndex, "谱表上方的 m 离 x=67 的音符最近")
        assertEquals("p", below.letter)
        assertEquals(1, below.noteIndex, "谱表下方的 p 离 x=180 的音符最近")
        assertEquals(0, above.systemIndex)
        assertEquals(0, below.systemIndex)
    }

    @Test
    fun doesNotAttachToTabNotesOrNonNotationLayouts() {
        val c = staffCanvas()
        c.glyph(50, 62, glyphM)
        val notation = staffLayout(300, 260)
        val detector = OmrRightHandFingeringDetector()
        // 只有 TAB 系统时 detect 返回空（不识别非五线谱系统）
        val tabLayout = PageLayout(
            300, 260,
            listOf(
                StaffSystem(0, StaffKind.TAB, (0 until 6).map { StaffLine(120.0 + it * 16.0, 1) }, 16.0, PixelRect(0, 0, 300, 260)),
            ),
            emptyList(),
        )
        assertTrue(detector.detect(c.image(), tabLayout).isEmpty())
        // 有 NOTATION 系统的版面里，挂接阶段不会把 TAB 音符当目标
        val mixed = PageLayout(
            300, 260,
            listOf(
                StaffSystem(0, StaffKind.NOTATION, (0 until 5).map { StaffLine(120.0 + it * 20.0, 1) }, 20.0, PixelRect(0, 0, 300, 260)),
                StaffSystem(1, StaffKind.TAB, (0 until 6).map { StaffLine(220.0 + it * 6.0, 1) }, 6.0, PixelRect(0, 200, 300, 260)),
            ),
            emptyList(),
        )
        val tabNote = OmrNotatedNote(
            notehead = OmrNotehead(blob(54.0, 140.0), systemIndex = 1, staffStep = 0),
            measureIndex = 0,
            pitch = null,
            soundingMidi = null,
        )
        val result = detector.detectForReading(c.image(), mixed, listOf(tabNote))
        assertTrue(result.isNotEmpty(), "NOTATION 版面应有 m 候选")
        assertTrue(result.all { it.noteIndex == null }, "TAB 音符不参与挂接：$result")
        // 同时也验证纯 NOTATION 版面能正常挂接
        val ok = detector.detectForReading(c.image(), notation, listOf(note(54.0)))
        assertTrue(ok.isNotEmpty() && ok.first().noteIndex == 0)
    }
}
