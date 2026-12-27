package com.guitarscore.visual

import com.guitarscore.contract.CONTRACT_VERSION
import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Event
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.Part
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.PlaybackStructure
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.SlurKind
import com.guitarscore.contract.SourceProvenance
import com.guitarscore.contract.KeyMode
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.StemDirection
import com.guitarscore.contract.SourceType
import com.guitarscore.contract.TieState
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.Transform
import com.guitarscore.contract.Viewport
import com.guitarscore.contract.Voice
import com.guitarscore.contract.bridge.toContractTuning
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning as ModelTuning
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.ScoreRenderer
import com.guitarscore.ui.render.SkiaMusicFont
import com.guitarscore.ui.render.SkiaRenderTarget
import org.jetbrains.skia.EncodedImageFormat
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.system.exitProcess

/*
 * T-0306 视觉回归：三十三个关键用例 + 固定视口基线 + 像素比对。
 *
 * 为什么不是「坐标断言」：排版契约能证明 x 来自 event_x，证明不了「画出来是对的」。
 * 一次阈值改动可能只把某个字形挪 1 px、或者把圈号挤到相邻弦上——单元测试全绿，但眼睛
 * 一看就错。这里把「眼睛检查」变成可重复的机器检查。
 *
 * 输入用直接构造的 Score（不是 MusicXML）：这些用例需要精确控制空弦 0 + 左手圈号、
 * 19 品两位数字、六弦同品横按、跨小节延音链等，MusicXML 夹具反而要绕过解析器与
 * DemoFingering 的自动指法，不可控。构造 Score 走的是排版层公开入口，与真实链路同构。
 *
 * 渲染与产品完全同一条路径：ScoreLayoutEngine → ScoreRenderer → SkiaRenderTarget，
 * 字体是随包的 Bravura，规则是默认 LayoutRules（演奏用例显式用 PERFORMANCE）。
 * 视口固定 800×1000、scale=1.0，所以三十三张基线可以逐像素比。
 *
 * 命令：
 *   baseline <outDir>                          生成（或更新）三十三张基线
 *   check <baselineDir> <actualDir> <diffDir>  渲染当前图并与基线比对
 */

private const val VIEW_W = 800
private const val VIEW_H = 1000
private const val TPQ = 480
private const val QUARTER = 480L
private const val EIGHTH = 240L
private const val SIXTEENTH = 120L
private const val HALF = 960L
private const val BAR = 1920L
private const val PART_ID = "P1"
private const val REVISION = 1L

// ── 比对口径 ────────────────────────────────────────────────────────────
// 像素判「不同」的门槛：单通道差 > 16/255。抗锯齿在同一套 Skia/字体/机器上是确定的，
// 但留一点余量，避免极小的浮点抖动被判成回归。
private const val PIXEL_DELTA = 16
// 全图差异像素上限：0.01% × 800×1000 = 80 px。一个符头 1 px 位移约产生 100+ 个差异
// 像素，会红；几十个抗锯齿边缘像素不会。
private const val MAX_CHANGED_RATIO = 0.0001
// 全图平均差（0..255）上限：80 个全黑差异像素摊到 80 万像素上约 0.026，留 3 倍余量。
private const val MAX_MEAN_DIFF = 0.08
// 16×16 分块最大差异率上限：6%（约 15 px）。抓「局部小字形挪 1 px」——全图差异率
// 可能只有 0.006%，但那一块的变化很显眼。
private const val MAX_BLOCK_RATIO = 0.06
private const val BLOCK = 16

private val PITCH_STEPS = listOf(
    PitchStep.C, PitchStep.C, PitchStep.D, PitchStep.D, PitchStep.E, PitchStep.F,
    PitchStep.F, PitchStep.G, PitchStep.G, PitchStep.A, PitchStep.A, PitchStep.B,
)
private val SHARP_PITCH_CLASSES = setOf(1, 3, 6, 8, 10)

private data class VisualCase(
    val id: String,
    val title: String,
    val why: String,
    val score: Score,
    val rules: LayoutRules = LayoutRules.PAGE,
    val mode: LayoutMode = LayoutMode.PAGE,
    val annotation: AnnotationLevel = AnnotationLevel.FULL,
    val expectedPrintedEvents: Int? = null,
    val expectedTimelineEvents: Int? = null,
)

private data class RenderedCase(
    val case: VisualCase,
    val timeline: LinearTimeline,
    val layout: LayoutResult,
    val glyphCounts: Map<String, Int>,
    val glyphs: List<com.guitarscore.contract.Glyph>,
    val image: BufferedImage,
    val pngBytes: ByteArray,
)

private data class CompareResult(
    val changedPixels: Int,
    val totalPixels: Int,
    val changedRatio: Double,
    val meanDiff: Double,
    val maxBlockRatio: Double,
    val worstBlock: String,
    val passed: Boolean,
    val failure: String?,
)

fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    when (args.firstOrNull()) {
        "baseline" -> {
            val outDir = File(args.getOrNull(1) ?: error("缺少输出目录"))
            val cases = cases()
            renderAll(cases, outDir)
            println()
            println("已生成 ${cases.size} 张基线 → ${outDir.path}")
            println("用例说明：core-test/visual/README.md；基线清单：${outDir.path}/manifest.txt")
        }
        "check" -> {
            val baselineDir = File(args.getOrNull(1) ?: error("缺少基线目录"))
            val actualDir = File(args.getOrNull(2) ?: error("缺少当前图目录"))
            val diffDir = File(args.getOrNull(3) ?: error("缺少差异图目录"))
            val code = checkAll(cases(), baselineDir, actualDir, diffDir)
            exitProcess(code)
        }
        "list" -> cases().forEach { case ->
            println("${case.id}\t${case.title}")
            println("  ${case.why}")
        }
        else -> {
            System.err.println("用法：VisualMain baseline <outDir> | check <baselineDir> <actualDir> <diffDir> | list")
            exitProcess(2)
        }
    }
}

// ── 三十三个用例 ────────────────────────────────────────────────────────

private fun cases(): List<VisualCase> = listOf(
    openStringCase(),
    highPositionCase(),
    fullBarreCase(),
    partialBarreCase(),
    chordCase(),
    ledgerLinesCase(),
    crossBarTieCase(),
    slursCase(),
    repeatsCase(),
    performanceCase(),
    accidentalCase(),
    rhythmCase(),
    slurAcrossSystemCase(),
    dotsCase(),
    rhythmRestsCase(),
    graceCase(),
    denseSixteenthsCase(),
    threeVoicesCase(),
    chordAccidentalsCase(),
    secondClustersCase(),
    threeVoiceOffsetCase(),
    graceAndBeamedChordCase(),
    dynamicsCase(),
    signaturesCase(),
    beamStubsCase(),
    graceTypesCase(),
    shortRestsCase(),
    pureStaffCase(),
    arcStackCase(),
    tabArcsCase(),
    chordSymbolCase(),
    tabOnlyCase(),
    tabTripletCase(),
)

/**
 * 1. 空弦音：品位数字 0 + 左手圈号 + 右手 pima 同时出现。
 * 三条文字通路（数字/圈/字母）在六线谱上叠在同一根弦的上下两侧，任何一条字号或
 * 居中口径错了，单看截图都不明显，但指法已经不可读。
 */
private fun openStringCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 64, string = 1, fret = 0, left = 1, right = "p"),
        note("m0e1", 0, 480, 59, string = 2, fret = 0, left = 1, right = "i"),
        note("m0e2", 0, 960, 55, string = 3, fret = 0, left = 1, right = "m"),
        note("m0e3", 0, 1440, 64, string = 1, fret = 0, left = 1, right = "a"),
    )
    return VisualCase(
        id = "01-open-string",
        title = "空弦音：0 品 + 左手圈号 + 右手 pima",
        why = "三条文字通路叠在同一根弦上下；字号/居中错 1 px 就不可读",
        score = scoreOf("01-open-string", listOf(measure(0, events))),
        expectedPrintedEvents = 4,
    )
}

/**
 * 2. 高把位：品位 19/17 是两位数，文字宽度按 2 个字符算。
 * 若沿用 1 个字符的宽度，数字中心会偏、相邻列会挤；19 品也是真实曲目会到的位置。
 */
private fun highPositionCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 69, string = 4, fret = 19, left = 4, right = "m"),
        note("m0e1", 0, 480, 72, string = 3, fret = 17, left = 3, right = "i"),
        note("m0e2", 0, 960, 74, string = 3, fret = 19, left = 4, right = "a"),
    )
    return VisualCase(
        id = "02-high-position",
        title = "高把位：两位品位数字 19/17",
        why = "两位数的 text width 与居中；按 1 字符算会把数字画偏",
        score = scoreOf("02-high-position", listOf(measure(0, events))),
        expectedPrintedEvents = 3,
    )
}

/**
 * 3. 全横按：同一品 5 品、六根弦同时按，六个品位数字与圈号挤在同一个 x。
 * L-D8 后左手圈号统一在 ABOVE_TAB（同一指号同列只画一次，所以六个 ① 只剩一个）、
 * pima 统一在 BELOW_TAB；低音区 + 圈号会自动加高本行 staff↔tab gap。
 * 避让只能改 y，不能改 x（F-04）。
 */
private fun fullBarreCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 69, string = 1, fret = 5, left = 1, right = "p", chord = "c1"),
        note("m0e1", 0, 0, 64, string = 2, fret = 5, left = 1, right = "i", chord = "c1"),
        note("m0e2", 0, 0, 60, string = 3, fret = 5, left = 1, right = "m", chord = "c1"),
        note("m0e3", 0, 0, 55, string = 4, fret = 5, left = 1, right = "a", chord = "c1"),
        note("m0e4", 0, 0, 50, string = 5, fret = 5, left = 1, right = "p", chord = "c1"),
        note("m0e5", 0, 0, 45, string = 6, fret = 5, left = 1, right = "i", chord = "c1"),
    )
    return VisualCase(
        id = "03-full-barre",
        title = "全横按：同一品六根弦，六个圈号挤在一列",
        why = "纵向避让的极限；圈号/数字重叠时是画丢了还是叠在一起",
        score = scoreOf("03-full-barre", listOf(measure(0, events))),
        expectedPrintedEvents = 6,
    )
}

/**
 * 4. 部分横按：3 根弦同品 7 品。比全横按少三根弦，三个音都写指 1，L-D8 去重后
 * 只剩一个圈号；同时覆盖「部分横按」这一真实指法形态。
 */
private fun partialBarreCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 71, string = 1, fret = 7, left = 1, right = "p", chord = "c1"),
        note("m0e1", 0, 0, 66, string = 2, fret = 7, left = 1, right = "i", chord = "c1"),
        note("m0e2", 0, 0, 62, string = 3, fret = 7, left = 1, right = "m", chord = "c1"),
    )
    return VisualCase(
        id = "04-partial-barre",
        title = "部分横按：3 根弦同品 7 品",
        why = "部分横按时圈号仍在同一列；三根弦的避让是否压到相邻弦",
        score = scoreOf("04-partial-barre", listOf(measure(0, events))),
        expectedPrintedEvents = 3,
    )
}

/**
 * 5. 和弦：四根弦同时发声、品位各不相同（0/1/0/2），低位音需要 1–3 条加线。
 * 纵向避让在「符头 + 加线 + 品位数字 + 圈号 + pima」五类字形同时出现时最容易出错；
 * L-D8 后圈号（指 1、2 各一个）在 ABOVE_TAB，pima 只放一行在 BELOW_TAB。
 */
private fun chordCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 64, string = 1, fret = 0, left = null, right = "p", chord = "c1"),
        note("m0e1", 0, 0, 60, string = 2, fret = 1, left = 1, right = "i", chord = "c1"),
        note("m0e2", 0, 0, 55, string = 3, fret = 0, left = null, right = "m", chord = "c1"),
        note("m0e3", 0, 0, 52, string = 4, fret = 2, left = 2, right = "a", chord = "c1"),
    )
    return VisualCase(
        id = "05-chord",
        title = "和弦：4 根弦、品位 0/1/0/2，含 1–3 条加线",
        why = "符头/加线/数字/圈号/pima 五类字形同列；避让压线最容易被忽略",
        score = scoreOf("05-chord", listOf(measure(0, events))),
        expectedPrintedEvents = 4,
    )
}

/**
 * 6. 谱表外音：C4 需要 1 条加线，A3 需要 2 条加线。
 * 加线画窄了会被符头盖住（T-0303 的坑），画宽了会伸到相邻列；只看坐标看不出来。
 */
private fun ledgerLinesCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 60, string = 2, fret = 1, left = 1, right = "i"),
        note("m0e1", 0, 480, 57, string = 3, fret = 2, left = 2, right = "m"),
        note("m0e2", 0, 960, 55, string = 3, fret = 0, left = null, right = "a"),
    )
    return VisualCase(
        id = "06-ledger-lines",
        title = "谱表外音：C4 一条加线、A3 两条加线",
        why = "加线太窄会被符头整条盖住；线下音是否真的多出一条线",
        score = scoreOf("06-ledger-lines", listOf(measure(0, events))),
        expectedPrintedEvents = 3,
    )
}

/**
 * 7. 延音线跨小节：8 小节，m3 末音与 m4 首音同音相连（G4）。
 * 排版按记谱顺序只印一遍；延音链跨过的断行边界不许断（F-03），所以两端必须同行。
 * 这条用例同时守「两端在同一行、且各印一次」与「L-D6c 的延音弧只有一条」。
 */
private fun crossBarTieCase(): VisualCase {
    val measures = (0 until 8).map { measureIndex ->
        val pattern = listOf(64, 67, 64, 60) // E4 G4 E4 C4
        val events = pattern.mapIndexed { eventIndex, midi ->
            val global = measureIndex * 4 + eventIndex
            val isTieStart = measureIndex == 3 && eventIndex == 3
            val isTieStop = measureIndex == 4 && eventIndex == 0
            val tie = when {
                isTieStart -> TieState(is_tie_start = true, is_tie_stop = false, tie_group_id = "t1")
                isTieStop -> TieState(is_tie_start = false, is_tie_stop = true, tie_group_id = "t1")
                else -> null
            }
            val (string, fret) = when (midi) {
                67 -> 1 to 3
                64 -> 1 to 0
                else -> 2 to 1
            }
            note(
                noteId = "m${measureIndex}e$eventIndex",
                measureIndex = measureIndex,
                onset = eventIndex * QUARTER,
                midi = midi,
                string = string,
                fret = fret,
                left = if (fret == 0) null else ((fret - 1) % 4) + 1,
                right = if (isTieStop) null else listOf("p", "i", "m", "a")[global % 4],
                tie = tie,
            )
        }
        measure(measureIndex, events)
    }
    return VisualCase(
        id = "07-cross-bar-tie",
        title = "延音线跨小节：m3 末音 → m4 首音（G4）",
        why = "延音链两端必须同行、各印一次；断行错开会把时值读成两个音",
        score = scoreOf("07-cross-bar-tie", measures),
        expectedPrintedEvents = 32,
        expectedTimelineEvents = 32,
    )
}

/**
 * 8. 连音线：滑音（s1）、击弦（s2）、勾弦（s3）串在同一根 2 弦上。
 * 这条用例守的是「目标音不画右手 pima」（F-03）、四个音的弦/品/圈号落点，
 * 以及 L-D6c 的三条连音弧。
 */
private fun slursCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 60, string = 2, fret = 1, left = 1, right = "p", slurIds = listOf("s1")),
        note("m0e1", 0, 480, 62, string = 2, fret = 3, left = 3, right = null, slurIds = listOf("s1", "s2")),
        note("m0e2", 0, 960, 64, string = 2, fret = 5, left = 4, right = null, slurIds = listOf("s2", "s3")),
        note("m0e3", 0, 1440, 62, string = 2, fret = 3, left = 3, right = null, slurIds = listOf("s3")),
    )
    val slurs = listOf(
        Slur("s1", "m0e0", "m0e1", SlurKind.SLIDE),
        Slur("s2", "m0e1", "m0e2", SlurKind.HAMMER_ON),
        Slur("s3", "m0e2", "m0e3", SlurKind.PULL_OFF),
    )
    return VisualCase(
        id = "08-slurs",
        title = "连音线：滑音/击弦/勾弦，目标音无右手 pima",
        why = "连音目标音不画右手标记（F-03）；三条弧必须各自连到相邻符头",
        score = scoreOf("08-slurs", listOf(measure(0, events)), slurs = slurs),
        expectedPrintedEvents = 4,
    )
}

/**
 * 13. 连音线跨行：m4 首音 → m6 末音。连音线不是延音线，允许跨 system（F-03）；
 * 跨行时起点行画到行尾、终点行从行首起，不能把弧整条丢掉，也不能因此拆行。
 */
private fun slurAcrossSystemCase(): VisualCase {
    val measures = (0 until 8).map { measureIndex ->
        val pattern = listOf(64, 67, 64, 60)
        val events = pattern.mapIndexed { eventIndex, midi ->
            val isStart = measureIndex == 4 && eventIndex == 0
            val isStop = measureIndex == 6 && eventIndex == 3
            val (string, fret) = when (midi) {
                67 -> 1 to 3
                64 -> 1 to 0
                else -> 2 to 1
            }
            note(
                noteId = "m${measureIndex}e$eventIndex",
                measureIndex = measureIndex,
                onset = eventIndex * QUARTER,
                midi = midi,
                string = string,
                fret = fret,
                left = if (fret == 0) null else ((fret - 1) % 4) + 1,
                right = if (isStop) null else listOf("p", "i", "m", "a")[(measureIndex * 4 + eventIndex) % 4],
                slurIds = if (isStart || isStop) listOf("s-cross") else emptyList(),
            )
        }
        measure(measureIndex, events)
    }
    return VisualCase(
        id = "13-slur-across-systems",
        title = "连音线跨行：m4 首音 → m6 末音",
        why = "连音线允许跨行：起点行画到行尾、终点行从行首起（行尾/行首半弧）",
        score = scoreOf(
            "13-slur-across-systems",
            measures,
            slurs = listOf(Slur("s-cross", "m4e0", "m6e3", SlurKind.LEGATO)),
        ),
        expectedPrintedEvents = 32,
        expectedTimelineEvents = 32,
    )
}

/**
 * 9. 反复：2 小节演奏两遍，排版只印一遍（RFC-2026-003）。
 * 时间轴 16 个线性事件、谱面 8 个事件；如果哪天改成按遍数印，图会变成 4 小节宽。
 */
private fun repeatsCase(): VisualCase {
    val measures = listOf(
        measure(0, listOf(
            note("m0e0", 0, 0, 64, 1, 0, null, "p"),
            note("m0e1", 0, 480, 67, 1, 3, 3, "i"),
            note("m0e2", 0, 960, 64, 1, 0, null, "m"),
            note("m0e3", 0, 1440, 60, 2, 1, 1, "a"),
        )),
        measure(1, listOf(
            note("m1e0", 1, 0, 67, 1, 3, 3, "p"),
            note("m1e1", 1, 480, 64, 1, 0, null, "i"),
            note("m1e2", 1, 960, 60, 2, 1, 1, "m"),
            note("m1e3", 1, 1440, 64, 1, 0, null, "a"),
        )),
    )
    val playback = PlaybackStructure(
        repeats = listOf(Repeat(from_measure_index = 0, to_measure_index = 1, times = 2)),
        voltas = emptyList(),
        jumps = emptyList(),
    )
    return VisualCase(
        id = "09-repeats",
        title = "反复：2 小节演奏两遍，谱面只印一遍",
        why = "按遍数印会把 2 小节印成 4 小节；截图尺寸/列数会立刻变",
        score = scoreOf("09-repeats", measures, playback = playback),
        expectedPrintedEvents = 8,
        expectedTimelineEvents = 16,
    )
}

/**
 * 10. 演奏模式：线距 2.88 mm（LayoutRules.PERFORMANCE）+ PERFORMANCE 分页（一行一页）。
 * 线距放大 1.92 倍后，所有「以 space 为单位」的规则必须同步放大；写死 px 的地方会露馅。
 */
private fun performanceCase(): VisualCase {
    val events = listOf(
        note("m0e0", 0, 0, 64, 1, 0, null, "p"),
        note("m0e1", 0, 480, 65, 1, 1, 1, "i"),
        note("m0e2", 0, 960, 67, 1, 3, 3, "m"),
        note("m0e3", 0, 1440, 69, 1, 5, 4, "a"),
        note("m0e4", 1, 0, 71, 1, 7, 4, "p"),
        note("m0e5", 1, 480, 72, 1, 8, 4, "i"),
        note("m0e6", 1, 960, 74, 1, 10, 4, "m"),
        note("m0e7", 1, 1440, 76, 1, 12, 4, "a"),
    )
    return VisualCase(
        id = "10-performance",
        title = "演奏模式：线距 2.88 mm，一行放大",
        why = "放大后仍以 space 为单位；任何写死 px 的字号/留白都会错位",
        score = scoreOf(
            "10-performance",
            listOf(measure(0, events.take(4)), measure(1, events.drop(4))),
        ),
        rules = LayoutRules.PERFORMANCE,
        mode = LayoutMode.PERFORMANCE,
        expectedPrintedEvents = 8,
    )
}

/**
 * 11. 临时记号：升/降/还原三种记号贴在各自符头左侧，带临时记号的谱面为谱号留出
 * 首列余量。最怕画错成：记号压在符头上、与符头不同高、首列记号压进谱号、或者
 * 只按旧对称半宽留白导致记号撞上前一列。
 */
private fun accidentalCase(): VisualCase {
    val flat = note("m0e1", 0, 480, 70, 1, 6, 3, "m", accidental = AccidentalDisplay.FLAT)
        .copy(pitch_name = "Bb4", step = PitchStep.B, alter = -1)
    val events = listOf(
        note("m0e0", 0, 0, 66, 1, 2, 2, "i", accidental = AccidentalDisplay.SHARP),
        flat,
        note("m0e2", 0, 960, 73, 1, 9, 4, "a", accidental = AccidentalDisplay.SHARP),
        note("m0e3", 0, 1440, 67, 1, 3, 2, "p", accidental = AccidentalDisplay.NATURAL),
    )
    return VisualCase(
        id = "11-accidentals",
        title = "临时记号：升/降/还原贴在符头左侧",
        why = "记号只占左侧；压符头、首列压谱号或不对称留白错都会立刻看见",
        score = scoreOf("11-accidentals", listOf(measure(0, events))),
        expectedPrintedEvents = 4,
    )
}


/**
 * 12. 节奏字形：全音符（空心、无符干）、二分音符（空心、有符干）、符干朝上/朝下、
 * 逐音八分符尾、八分符杠组、十六分符杠组（两层符杠）。最怕画错成：全音符还长符干、
 * 二分音符符头仍是实心、符尾长在杆端之外、符杠组被断到两行或层数不对。
 */
private fun rhythmCase(): VisualCase {
    val whole = note("m0e0", 0, 0, 64, 1, 0, null, "p")
        .copy(duration_tick = BAR)
    val halfUp = note("m1e0", 1, 0, 60, 2, 0, null, "i")
        .copy(duration_tick = HALF, stem_direction = StemDirection.UP)
    val halfDown = note("m1e1", 1, 960, 76, 1, 0, null, "m")
        .copy(duration_tick = HALF, stem_direction = StemDirection.DOWN)
    val sixteenths = listOf(
        note("m2e0", 2, 0, 64, 1, 0, null, "p").copy(duration_tick = SIXTEENTH, beam_group_id = "sixteenths"),
        note("m2e1", 2, 120, 67, 2, 0, null, "i").copy(duration_tick = SIXTEENTH, beam_group_id = "sixteenths"),
        note("m2e2", 2, 240, 71, 3, 0, null, "m").copy(duration_tick = SIXTEENTH, beam_group_id = "sixteenths"),
        note("m2e3", 2, 360, 74, 4, 0, null, "a").copy(duration_tick = SIXTEENTH, beam_group_id = "sixteenths"),
    )
    val eighths = listOf(
        note("m2e4", 2, 480, 76, 1, 0, null, "p").copy(duration_tick = EIGHTH, beam_group_id = "eighths"),
        note("m2e5", 2, 720, 72, 2, 0, null, "i").copy(duration_tick = EIGHTH, beam_group_id = "eighths"),
    )
    val singleFlags = listOf(
        note("m2e6", 2, 960, 69, 3, 0, null, "m").copy(duration_tick = EIGHTH),
        note("m2e7", 2, 1200, 67, 4, 0, null, "a").copy(duration_tick = EIGHTH),
    )
    val lastQuarter = note("m2e8", 2, 1440, 64, 1, 0, null, "p")
    return VisualCase(
        id = "12-rhythm",
        title = "节奏字形：空心符头、符干方向、符尾与符杠",
        why = "全音符不能有符干、二分符头要空心、符尾必须在杆端、两层符杠和成组断行不能错",
        score = scoreOf(
            "12-rhythm",
            listOf(
                measure(0, listOf(whole)),
                measure(1, listOf(halfUp, halfDown)),
                measure(2, sixteenths + eighths + singleFlags + lastQuarter),
            ),
        ),
        expectedPrintedEvents = 12,
    )
}

/**
 * 14. 附点（L-D6d）：单点/复附点、休止符附点、附点八分与十六分同组符杠。
 * 最怕画错成：点落在符头左边或本来在间里的音被上移、复点横向间距不对、
 * 休止符没有点、成杠音符的点被符杠/符尾吞掉、或者点撞到下一列。
 */
private fun dotsCase(): VisualCase {
    val measure0 = listOf(
        note("m0e0", 0, 0, 64, 1, 0, null, "p").copy(duration_tick = 720L, dots = 1),
        note("m0e1", 0, 720, 65, 1, 1, 1, "i").copy(duration_tick = 360L, dots = 1),
        note("m0e2", 0, 1080, 67, 1, 3, 3, "m").copy(duration_tick = 840L, dots = 2),
    )
    // 用附点四分休止（720）而不是附点二分：休止符时值字形尚未实现，渲染层目前
    // 把任何休止都画成四分休止；本用例只钉附点，避免把错误的二分休止形状写进基线。
    val dottedQuarterRest = note("m1e0", 1, 0, 64, 1, 0, null, null).copy(
        is_rest = true,
        duration_tick = 720L,
        pitch_midi = null,
        pitch_name = null,
        step = null,
        alter = null,
        octave = null,
        string_id = null,
        fret = null,
        left_finger = null,
        right_finger = null,
        dots = 1,
    )
    val measure1 = listOf(
        dottedQuarterRest,
        note("m1e1", 1, 720, 67, 1, 3, 3, "p").copy(duration_tick = 720L, dots = 1),
        note("m1e2", 1, 1440, 64, 1, 0, null, "p").copy(duration_tick = 480L, dots = 0),
    )
    val measure2 = listOf(
        note("m2e0", 2, 0, 64, 1, 0, null, "p").copy(
            duration_tick = 360L,
            beam_group_id = "dotbeam",
            dots = 1,
        ),
        note("m2e1", 2, 360, 65, 2, 1, 1, "i").copy(
            duration_tick = 120L,
            beam_group_id = "dotbeam",
            dots = 0,
        ),
        note("m2e2", 2, 480, 67, 1, 3, 3, "m").copy(duration_tick = 720L, dots = 1),
        note("m2e3", 2, 1200, 71, 1, 7, 4, "a").copy(duration_tick = 720L, dots = 1),
    )
    return VisualCase(
        id = "14-dots",
        title = "附点：单点/复附点、休止符附点与附点八分成杠",
        why = "点要在符头右侧、在线上时落在上方间里；复点间距、休止符附点、成杠音符的右包络不能错",
        score = scoreOf(
            "14-dots",
            listOf(measure(0, measure0), measure(1, measure1), measure(2, measure2)),
        ),
        expectedPrintedEvents = 10,
    )
}

/**
 * 15. 休止符时值（L-D6e）：全/二分/四分/八分/十六分/三十二分/六十四分。
 *
 * 最怕画错成：所有休止符还是四分形状、全休止符没有挂在第四线而是居中、二分休止符
 * 没有坐在中线上、长休止符（十六分/六十四分）被墨迹居中后整体上移、或休止符长出
 * 符干/符尾。第 1 小节放一个全休止符（挂在线 4 下方），第 2 小节依次是二分（坐
 * 中线 3 上方）、四分、八分、十六分、三十二分和两个六十四分（填满 4/4）。
 */
private fun rhythmRestsCase(): VisualCase {
    val whole = restEvent("m0r0", 0, 0, BAR)
    val measure1 = listOf(
        restEvent("m1r0", 1, 0, HALF),
        restEvent("m1r1", 1, 960, QUARTER),
        restEvent("m1r2", 1, 1440, EIGHTH),
        restEvent("m1r3", 1, 1680, SIXTEENTH),
        restEvent("m1r4", 1, 1800, 60L),
        restEvent("m1r5", 1, 1860, 30L),
        restEvent("m1r6", 1, 1890, 30L),
    )
    return VisualCase(
        id = "15-rhythm-rests",
        title = "休止符时值：全/二分/四分/八分/十六分/三十二分/六十四分",
        why = "全休止符挂在线 4、二分坐在中线、短休止符不能因墨迹居中而上移，且不产生符干/符尾",
        score = scoreOf(
            "15-rhythm-rests",
            listOf(measure(0, listOf(whole)), measure(1, measure1)),
        ),
        expectedPrintedEvents = 8,
    )
}

/**
 * 16. 装饰音（L-D6g）：主音之前的独立小符头列、缩小的符干与斜杠；同一 onset 的多个
 * 装饰音各占一列，装饰音和弦共用一根符干。最怕画错成：装饰音还是普通符头、符干仍是
 * 全长、斜杠方向反了、多个装饰音被撑成普通列宽、或装饰音吞掉主音的符干/符杠/品位数字。
 */
private fun graceCase(): VisualCase {
    val m0 = listOf(
        graceNote("m0g0", 0, 0, 65, 1, 1, 1, "i"),
        note("m0e0", 0, 0, 64, 1, 0, null, "p"),
        graceNote("m0g1", 0, 480, 69, 1, 5, 1, "i"),
        note("m0e1", 0, 480, 67, 1, 3, 2, "m"),
        graceNote("m0g2", 0, 960, 71, 1, 7, 3, "i"),
        note("m0e2", 0, 960, 69, 1, 5, 1, "a"),
        graceNote("m0g3", 0, 1440, 72, 1, 8, 2, "i"),
        note("m0e3", 0, 1440, 71, 1, 7, 3, "m"),
    )
    val m1 = listOf(
        graceNote("m1g0", 1, 0, 62, 2, 3, 2, "i"),
        graceNote("m1g1", 1, 0, 64, 2, 5, 3, "m"),
        note("m1e0", 1, 0, 67, 1, 3, 2, "p"),
        note("m1e1", 1, 480, 69, 1, 5, 1, "i"),
        note("m1e2", 1, 960, 71, 1, 7, 3, "m"),
        note("m1e3", 1, 1440, 72, 1, 8, 2, "a"),
    )
    val m2 = listOf(
        graceNote("m2g0", 2, 0, 76, 1, 12, 1, "a"),
        note("m2e0", 2, 0, 69, 1, 5, 1, "p"),
        graceNote("m2g1", 2, 480, 52, 4, 2, 2, "i"),
        note("m2e1", 2, 480, 62, 2, 3, 2, "m"),
        note("m2e2", 2, 960, 67, 1, 3, 2, "i"),
        note("m2e3", 2, 1440, 71, 1, 7, 3, "a"),
    )
    return VisualCase(
        id = "16-grace-notes",
        title = "装饰音：独立小符头列、符干与斜杠",
        why = "装饰音要小、排在主音前、斜杠穿过符头；多个装饰音要紧凑，不能吞掉主音或把它推成普通列",
        score = scoreOf(
            "16-grace-notes",
            listOf(measure(0, m0), measure(1, m1), measure(2, m2)),
        ),
        expectedPrintedEvents = 20,
    )
}

/**
 * 17. 高把位密集 16 分（L-D10）：两位品位 12–15、八分/十六分成组符杠、全部指法与把位号。
 * 最怕画错成：两位数品位按一位算宽度导致相邻列相撞；符杠层数/断行错了；高音符干把行顶
 * 撑出页面；或者标注在密集列里被避让掉。
 */
private fun denseSixteenthsCase(): VisualCase {
    fun measureEvents(measureIndex: Int): List<Event> = (0 until 16).map { index ->
        val fret = 12 + index % 4
        val midi = 76 + index % 4
        note(
            "m${measureIndex}e$index",
            measureIndex,
            index * SIXTEENTH,
            midi,
            1,
            fret,
            index % 4 + 1,
            listOf("p", "i", "m", "a")[index % 4],
        ).copy(
            duration_tick = SIXTEENTH,
            stem_direction = StemDirection.UP,
            beam_group_id = "m${measureIndex}g${index / 4}",
        )
    }
    return VisualCase(
        id = "17-dense-sixteenths",
        title = "高把位密集 16 分：两位品位、四音一组符杠",
        why = "两位数品位不能撞列；16 分符杠两层；高把位指法与符干不能出界",
        score = scoreOf(
            "17-dense-sixteenths",
            listOf(measure(0, measureEvents(0)), measure(1, measureEvents(1))),
        ),
        expectedPrintedEvents = 32,
    )
}

/**
 * 18. 三声部交织（L-D10）：旋律/内声部/低音同一时刻共列、不同时刻错开。
 * 最怕画错成：同 onset 的多个声部各占一列、音头/品位数字互相覆盖、或某个声部整段丢失。
 */
private fun threeVoicesCase(): VisualCase {
    val measures = (0 until 2).map { measureIndex ->
        val melody = (0 until 4).map { index ->
            note(
                "m${measureIndex}v0e$index", measureIndex, index * QUARTER, 72 + index, 1,
                12 + index, 1, "p",
            ).copy(voice_index = 0, chord_id = "m${measureIndex}v0e$index")
        }
        val inner = (0 until 4).map { index ->
            note(
                "m${measureIndex}v1e$index", measureIndex,
                EIGHTH + index * QUARTER, 64 + index, 2, 5, 2, "i",
            ).copy(duration_tick = EIGHTH, voice_index = 1, chord_id = "m${measureIndex}v1e$index")
        }
        val bass = (0 until 4).map { index ->
            note(
                "m${measureIndex}v2e$index", measureIndex, index * QUARTER, 48 + index, 6,
                3 + index, 3, "m",
            ).copy(voice_index = 2, chord_id = "m${measureIndex}v2e$index")
        }
        measureWithVoices(measureIndex, listOf(melody, inner, bass))
    }
    return VisualCase(
        id = "18-three-voices",
        title = "三声部交织：同拍共列、拍间内声部穿行",
        why = "同一 onset 的三声部只占一个 x，但符头/品位数字/圈号各自可见；L-D11 起拍点上的旋律与低音各一根符干、拍间八分独立带尾",
        score = scoreOf("18-three-voices", measures),
        expectedPrintedEvents = 24,
    )
}

/**
 * 19. 四音和弦 + 临时记号（L-D10）：相邻二度的记号横向错开，高把位和弦带把位号。
 * 最怕画错成：二度记号叠在同一 x；四音和弦的品位数字/圈号被丢；合弦互相压住。
 */
private fun chordAccidentalsCase(): VisualCase {
    val m0 = listOf(
        // 和弦 A：D#3/E3 与 G#4/A4 两对二度。
        note("m0a1", 0, 0, 51, 5, 6, 1, "p", chord = "c0").copy(accidental_display = AccidentalDisplay.SHARP),
        note("m0a2", 0, 0, 52, 4, 2, 2, "p", chord = "c0").copy(accidental_display = AccidentalDisplay.NATURAL),
        note("m0a3", 0, 0, 68, 2, 9, 3, "p", chord = "c0").copy(accidental_display = AccidentalDisplay.SHARP),
        note("m0a4", 0, 0, 69, 1, 5, 4, "p", chord = "c0").copy(accidental_display = AccidentalDisplay.NATURAL),
        // 和弦 B：F#3/G3 与 A#4/B4 两对二度。
        note("m0b1", 0, 960, 54, 4, 4, 1, "i", chord = "c1").copy(accidental_display = AccidentalDisplay.SHARP),
        note("m0b2", 0, 960, 55, 3, 0, 0, "i", chord = "c1").copy(accidental_display = AccidentalDisplay.NATURAL),
        note("m0b3", 0, 960, 70, 2, 11, 3, "i", chord = "c1").copy(accidental_display = AccidentalDisplay.SHARP),
        note("m0b4", 0, 960, 71, 1, 7, 4, "i", chord = "c1").copy(accidental_display = AccidentalDisplay.NATURAL),
    )
    val m1 = listOf(
        // 部分横按 + 伸展：2–4 弦同品 7（食指 1 只画一个圈号），1 弦 10 品（指 4）。
        note("m1a1", 1, 0, 52, 5, 7, 1, "p", chord = "barre"),
        note("m1a2", 1, 0, 57, 4, 7, 1, "p", chord = "barre"),
        note("m1a3", 1, 0, 62, 3, 7, 1, "p", chord = "barre"),
        note("m1a4", 1, 0, 74, 1, 10, 4, "p", chord = "barre"),
        // 高把位四音和弦：12 品横按 + 10 品伸展。
        note("m1b1", 1, 960, 60, 4, 10, 4, "m", chord = "high"),
        note("m1b2", 1, 960, 67, 3, 12, 1, "m", chord = "high"),
        note("m1b3", 1, 960, 71, 2, 12, 1, "m", chord = "high"),
        note("m1b4", 1, 960, 76, 1, 12, 1, "m", chord = "high"),
    )
    return VisualCase(
        id = "19-chord-accidentals",
        title = "四音和弦加临时记号与部分横按伸展",
        why = "相邻二度记号错开且不压上一列；四音和弦的品位数字/圈号/把位号全部保留；同指号只画一个圈号",
        score = scoreOf("19-chord-accidentals", listOf(measure(0, m0), measure(1, m1))),
        expectedPrintedEvents = 16,
    )
}

/**
 * 20. 二度符头错位（L-D10b）：两音/三音/四音连续二度、附点二度、低音区二度加线、
 * 下符干二度、二度临时记号，以及「被右移的符头」上的延音线端点。
 *
 * 最怕画错成：二度高音仍压在低音上（两个符头叠成一团）；三音/四音连续二度只移一个
 * 音、剩余音继续相撞；符干被带走或与符头脱开；附点/加线留在旧位置；延音线仍从
 * `event_x` 起弧而不是从被右移的符头起弧。
 */
private fun secondClustersCase(): VisualCase {
    val m0 = listOf(
        // 两音二度 C4/D4。
        note("m0a1", 0, 0, 60, 5, 3, 3, "p", chord = "a"),
        note("m0a2", 0, 0, 62, 4, 0, null, "i", chord = "a"),
        // 三音连续二度 C4/D4/E4：C、E 在原位，D 右移。
        note("m0b1", 0, 480, 60, 5, 3, 3, "p", chord = "b"),
        note("m0b2", 0, 480, 62, 4, 0, null, "i", chord = "b"),
        note("m0b3", 0, 480, 64, 1, 0, null, "a", chord = "b"),
        // 四音连续二度 D4/E4/F4/G4：D、F 在原位，E、G 右移。
        note("m0c1", 0, 960, 62, 4, 0, null, "p", chord = "c"),
        note("m0c2", 0, 960, 64, 1, 0, null, "i", chord = "c"),
        note("m0c3", 0, 960, 65, 3, 10, 3, "m", chord = "c"),
        note("m0c4", 0, 960, 67, 2, 8, 4, "a", chord = "c"),
        // 二度 + 两个临时记号：D#4/E4。记号仍排在整列左侧（高音记号再左移一格）。
        note("m0d1", 0, 1440, 63, 3, 8, 3, "p", chord = "d", accidental = AccidentalDisplay.SHARP),
        note("m0d2", 0, 1440, 64, 2, 5, 4, "i", chord = "d", accidental = AccidentalDisplay.NATURAL),
    )
    val m1 = listOf(
        // 附点二度 C4/D4：两个附点排在右移后的高音符头之后，成同一列。
        note("m1a1", 1, 0, 60, 5, 3, 3, "p", chord = "e")
            .copy(duration_tick = 720L, dots = 1),
        note("m1a2", 1, 0, 62, 4, 0, null, "i", chord = "e")
            .copy(duration_tick = 720L, dots = 1),
        note("m1b1", 1, 720, 62, 4, 0, null, "i").copy(duration_tick = 720L, dots = 1),
        note("m1c1", 1, 1440, 62, 4, 0, null, "i").copy(duration_tick = 480L),
    )
    val m2 = listOf(
        // 低音区二度 A3/B3 + 下符干：共享的第 1 条加线要盖过 B3 的右移符头。
        note("m2a1", 2, 0, 57, 4, 7, 2, "p", chord = "f").copy(stem_direction = StemDirection.DOWN),
        note("m2a2", 2, 0, 59, 3, 4, 1, "i", chord = "f").copy(stem_direction = StemDirection.DOWN),
    )
    val m3 = listOf(
        // 延音线从被右移的 D4 符头右缘起弧，连到下一个 D4；本小节不加附点，
        // 避免与「弧不进纵向避让」这个独立限制混在同一个基线里。
        note("m3a1", 3, 0, 60, 5, 3, 3, "p", chord = "g"),
        note(
            "m3a2", 3, 0, 62, 4, 0, null, "i", chord = "g",
            tie = TieState(is_tie_start = true, is_tie_stop = false, tie_group_id = "second-tie"),
        ),
        note(
            "m3b1", 3, 480, 62, 4, 0, null, "i",
            tie = TieState(is_tie_start = false, is_tie_stop = true, tie_group_id = "second-tie"),
        ),
    )
    return VisualCase(
        id = "20-second-clusters",
        title = "二度符头错位：两/三/四音连续二度、附点、加线与延音线",
        why = "二度高音右移一个符头宽、按奇偶交替且不带走符干；加线/附点/延音线端点跟符头；记号仍留在左侧记号列",
        score = scoreOf(
            "20-second-clusters",
            listOf(measure(0, m0), measure(1, m1), measure(2, m2), measure(3, m3)),
        ),
        expectedPrintedEvents = 20,
    )
}

/**
 * 21. 同 onset 三声部：两路上行声部按线位从低到高留 0/1 个符头宽（L-D12）。
 * 最怕画错成：同向声部共用一根符干/一个符头 x；符头被移走后符干没跟上；
 * 被移的符头与下一列撞上；或者 TAB 的品位数字也跟着离开 event_x。
 */
private fun threeVoiceOffsetCase(): VisualCase {
    val v0 = listOf(
        note("m0v0e0", 0, 0, 67, 1, 3, 3, "p"),
        note("m0v0e1", 0, 480, 69, 1, 5, 4, "p"),
    ).map { it.copy(voice_index = 0, stem_direction = StemDirection.UP) }
    val v1 = listOf(
        note("m0v1e0", 0, 0, 60, 2, 1, 1, "i"),
        note("m0v1e1", 0, 480, 62, 2, 3, 3, "i"),
    ).map { it.copy(voice_index = 1, stem_direction = StemDirection.DOWN) }
    val v2 = listOf(
        note("m0v2e0", 0, 0, 55, 4, 5, 2, "m"),
        note("m0v2e1", 0, 480, 57, 4, 7, 2, "m"),
    ).map { it.copy(voice_index = 2, stem_direction = StemDirection.UP) }
    return VisualCase(
        id = "21-three-voice-offset",
        title = "同 onset 三声部：同向声部按线位右移一个符头宽",
        why = "两路上行声部分别留 0/1 个符头宽；符干、符头随声部走，TAB 品位数字仍共用 event_x",
        score = scoreOf(
            "21-three-voice-offset",
            listOf(measureWithVoices(0, listOf(v0, v1, v2))),
        ),
        expectedPrintedEvents = 6,
    )
}

/**
 * 22. 装饰音多声部符干与带符杠和弦全组方向（L-D13）。
 *
 * m0：同一装饰音和弦里两个声部共享 `chord_id`，v0 向上、v1 向下；两条符文各贴
 * 各的符头侧，不再共用一根符干/一条斜杠。
 * m1：四个八分和弦只有最高音带 `beam_group_id`，同声部低音 G3 把整组方向拉成
 * UP。最怕画错成：两个装饰音声部仍叠成一根符干；符杠方向只看最高音而向下。
 */
private fun graceAndBeamedChordCase(): VisualCase {
    val g0 = graceNote("m0g0", 0, 0, 72, 1, 8, 3, "a").copy(
        voice_index = 0,
        chord_id = "grace-chord",
        stem_direction = StemDirection.UP,
    )
    val g1 = graceNote("m0g1", 0, 0, 48, 5, 3, 3, "m").copy(
        voice_index = 1,
        chord_id = "grace-chord",
        stem_direction = StemDirection.DOWN,
    )
    val main0 = note("m0e0", 0, 0, 64, 1, 0, null, "p").copy(
        voice_index = 0,
        duration_tick = BAR,
        stem_direction = StemDirection.UP,
    )
    val main1 = note("m0e1", 0, 0, 60, 2, 1, 1, "i").copy(
        voice_index = 1,
        duration_tick = BAR,
        stem_direction = StemDirection.DOWN,
    )
    val m0 = measureWithVoices(0, listOf(listOf(g0, main0), listOf(g1, main1)))

    val chords = (0 until 4).flatMap { index ->
        val high = note(
            "m1h$index", 1, index * EIGHTH, 74, 1, 10, 4, "a",
            chord = "chord$index",
        ).copy(duration_tick = EIGHTH, beam_group_id = "m1-beam")
        val low = note(
            "m1l$index", 1, index * EIGHTH, 55, 4, 5, 2, "m",
            chord = "chord$index",
        ).copy(duration_tick = EIGHTH)
        listOf(high, low)
    }
    val m1 = measure(1, chords + restEvent("m1r", 1, 4 * EIGHTH, 2 * EIGHTH))

    return VisualCase(
        id = "22-grace-beamed-chords",
        title = "装饰音多声部符干 + 带符杠和弦全组方向",
        why = "装饰音和弦按声部拆符干/斜杠；只有最高音带 beam id 的和弦也要按本声部全组音定符杠方向",
        score = scoreOf("22-grace-beamed-chords", listOf(m0, m1)),
        expectedPrintedEvents = 13,
    )
}

/**
 * 23. 力度记号（L-D6i）。
 *
 * m0：p / mf 在四分音符列上；m1：f 在首拍，双音和弦两音都写 mp（同列同值只画一次），
 * 末拍休止。m1 的和弦同列有两枚不同 pima（i/m），会把 pima 行叠成两行；力度必须落在
 * 整行 pima 的最下方，不能压住第二个 pima。最怕画错成：力度压到 pima/弦线；同列同值
 * 重复画两次；力度越出本行下留白撞到下一行。
 */
/**
 * 24. 调号/拍号（L-D6j）。
 *
 * m0：D 大调（2 升）4/4；m1 小节中途换成 B♭ 大调（2 降）3/4。最怕画错成：
 * 行首没有升号/拍号、拍号压到首列、中途签名跨过小节线或压住第 2 小节首音、
 * 调号线位错（升号 F5/C5、降号 B4/E5）。
 */
private fun signaturesCase(): VisualCase {
    val m0 = measure(
        0,
        listOf(
            note("m0e0", 0, 0, 62, 2, 3, 2, "i"),
            note("m0e1", 0, 480, 66, 2, 5, 4, "m"),
            note("m0e2", 0, 960, 69, 1, 5, 2, "i"),
            note("m0e3", 0, 1440, 74, 1, 2, 1, "a"),
        ),
    )
    // 3/4 小节：事件只占 3 拍；start_tick 手动接在 m0 的 4 拍之后。
    val m1 = measure(
        1,
        listOf(
            note("m1e0", 1, 0, 65, 1, 1, 1, "i"),
            note("m1e1", 1, 480, 69, 1, 4, 4, "m"),
            note("m1e2", 1, 960, 74, 1, 8, 4, "a"),
        ),
        duration = 3 * QUARTER,
    ).copy(start_tick = BAR)
    return VisualCase(
        id = "24-key-time-signature",
        title = "调号/拍号：行首与中途变化",
        why = "行首 2 升 + 4/4，第 2 小节中途换 2 降 + 3/4；不能跨小节线/压首列，线位要对",
        score = scoreOf(
            "24-key-time-signature",
            listOf(m0, m1),
            keySignatures = listOf(
                KeySignature(0, 2, KeyMode.MAJOR),
                KeySignature(1, -2, KeyMode.MAJOR),
            ),
            timeSignatures = listOf(
                TimeSignature(0, 4, 4),
                TimeSignature(1, 3, 4),
            ),
        ),
        expectedPrintedEvents = 7,
    )
}

/**
 * 25. 符杠短桩缺口（L-D6k）。
 *
 * m0：16–8–16（组首/组尾两根短桩都指向中间八分符干）、8–16–8（中间十六分孤立短桩向左）、
 * 8–8–16（组尾短桩向左）、单个八分符尾。
 * m1：四个十六分（两层全宽符杠）、16–16–8–8（次层跨前两根）、8–16–16（次层跨后两根）、
 * 单个八分符尾。最怕画错成：短桩一直顶到相邻符干、短桩长度被压成 0 还画出来、
 * 全宽次层符杠被缩短、短桩方向反了。
 */
private fun beamStubsCase(): VisualCase {
    // 直接列出每组每个音的时值，避免从品位/音高反推时值看错。
    data class N(val id: String, val onset: Long, val midi: Int, val fret: Int, val dur: Long, val group: String?)
    fun bar(measureIndex: Int, notes: List<N>): List<Event> = notes.map { n ->
        note("m${measureIndex}${n.id}", measureIndex, n.onset, n.midi, 1, n.fret, null, null).copy(
            duration_tick = n.dur,
            beam_group_id = n.group,
        )
    }
    val m0 = bar(
        0,
        listOf(
            N("a0", 0, 64, 0, SIXTEENTH, "a"), N("a1", 120, 65, 1, EIGHTH, "a"),
            N("a2", 360, 67, 3, SIXTEENTH, "a"),
            N("b0", 480, 69, 5, EIGHTH, "b"), N("b1", 720, 71, 7, SIXTEENTH, "b"),
            N("b2", 840, 72, 8, EIGHTH, "b"),
            N("c0", 1080, 74, 10, EIGHTH, "c"), N("c1", 1320, 76, 12, EIGHTH, "c"),
            N("c2", 1560, 77, 13, SIXTEENTH, "c"),
            N("d0", 1680, 79, 15, EIGHTH, null),
        ),
    )
    val m1 = bar(
        1,
        listOf(
            N("a0", 0, 64, 0, SIXTEENTH, "d"), N("a1", 120, 65, 1, SIXTEENTH, "d"),
            N("a2", 240, 67, 3, SIXTEENTH, "d"), N("a3", 360, 69, 5, SIXTEENTH, "d"),
            N("b0", 480, 71, 7, SIXTEENTH, "e"), N("b1", 600, 72, 8, SIXTEENTH, "e"),
            N("b2", 720, 74, 10, EIGHTH, "e"), N("b3", 960, 76, 12, EIGHTH, "e"),
            N("c0", 1200, 77, 13, EIGHTH, "f"), N("c1", 1440, 79, 15, SIXTEENTH, "f"),
            N("c2", 1560, 81, 17, SIXTEENTH, "f"),
            N("d0", 1680, 83, 19, EIGHTH, null),
        ),
    )
    return VisualCase(
        id = "25-beam-stubs",
        title = "符杠短桩缺口：部分次层符杠不碰相邻符干",
        why = "短桩必须停在相邻符干前留缺口；全宽次层符杠与主符杠不能缩短；短桩方向不能反",
        score = scoreOf("25-beam-stubs", listOf(measure(0, m0), measure(1, m1))),
        expectedPrintedEvents = 22,
    )
}

/**
 * 26. 装饰音类型与符尾（L-D6l）：契约 1.2.0 的 grace_type / grace_slash / dots。
 *
 * m0：slash=true 的三连装饰音（eighth/16th/32nd）与一个 64th，附在季度主音前；
 * m1：slash=false 不画斜杠的装饰音（eighth/16th/64th），最后一个带附点；
 * m2：128th（5 层符尾）与 1024th（8 层符尾）+ 一个带附点的无斜杠 eighth。
 * 最怕画错成：符尾没按类型画/层数错、符尾仍是普通大小没缩放、斜杠 false 还画、
 * 附点仍按普通符头尺寸/位置、杆端没对齐，或旧 16 号用例（grace_slash=null）被改掉。
 */
private fun graceTypesCase(): VisualCase {
    val m0 = listOf(
        graceNote("m0g0", 0, 0, 65, 1, 1, 1, "i").copy(grace_type = "eighth", grace_slash = true),
        graceNote("m0g1", 0, 0, 67, 1, 3, 2, "m").copy(grace_type = "16th", grace_slash = true),
        graceNote("m0g2", 0, 0, 69, 1, 5, 1, "a").copy(grace_type = "32nd", grace_slash = true),
        note("m0e0", 0, 0, 64, 1, 0, null, "p"),
        graceNote("m0g3", 0, 480, 67, 1, 3, 2, "m").copy(grace_type = "64th", grace_slash = true),
        note("m0e1", 0, 480, 64, 1, 0, null, "p"),
        note("m0e2", 0, 960, 69, 1, 5, 1, "a"),
        note("m0e3", 0, 1440, 71, 1, 7, 3, "m"),
    )
    val m1 = listOf(
        graceNote("m1g0", 1, 0, 62, 2, 3, 2, "i").copy(grace_type = "eighth", grace_slash = false),
        note("m1e0", 1, 0, 59, 2, 0, null, "p"),
        graceNote("m1g1", 1, 480, 65, 1, 1, 1, "i").copy(grace_type = "16th", grace_slash = false),
        note("m1e1", 1, 480, 64, 1, 0, null, "p"),
        note("m1e2", 1, 960, 67, 1, 3, 2, "m"),
        graceNote("m1g2", 1, 1440, 69, 1, 5, 1, "a").copy(
            grace_type = "64th",
            grace_slash = false,
            dots = 1,
        ),
        note("m1e3", 1, 1440, 71, 1, 7, 3, "m"),
    )
    val m2 = listOf(
        graceNote("m2g0", 2, 0, 76, 1, 12, 1, "a").copy(grace_type = "128th", grace_slash = true),
        note("m2e0", 2, 0, 76, 1, 12, 1, "a"),
        graceNote("m2g1", 2, 480, 79, 1, 15, 3, "m").copy(grace_type = "1024th", grace_slash = true),
        note("m2e1", 2, 480, 76, 1, 12, 1, "a"),
        graceNote("m2g2", 2, 960, 65, 1, 1, 1, "i").copy(
            grace_type = "eighth",
            grace_slash = false,
            dots = 1,
        ),
        note("m2e2", 2, 960, 64, 1, 0, null, "p"),
        note("m2e3", 2, 1440, 69, 1, 5, 1, "a"),
    )
    return VisualCase(
        id = "26-grace-types",
        title = "装饰音类型与符尾：eighth–1024th、斜杠开关与附点",
        why = "符尾按 <type> 画并缩放到 75%、杆端对齐；斜杠 false 不画；附点按比例缩小；旧 16 号用例不重出",
        score = scoreOf("26-grace-types", listOf(measure(0, m0), measure(1, m1), measure(2, m2))),
        expectedPrintedEvents = 22,
    )
}

/**
 * 27. 128–1024 分时值（L-D6m）：时值枚举扩到 1024 分，音符符尾与休止符都不再回退到
 * 64 分。TPQ 取 3840，才能精确表示 1024 分（15 tick）。
 *
 * m0：3 个四分 + 3 个十六分 + 128 分/256 分/512 分/1024 分/1024 分休止
 * + 32 分/64 分音符（时值合计 15360 tick，正好 4/4）。最怕画错成：128 分及更短
 * 休止符退回四分/六十四分字样、音符符尾层数停在 4 层、或短休止符的原点离开中线。
 */
private fun shortRestsCase(): VisualCase {
    val events = listOf(
        note("m0n0", 0, 0, 64, 2, 0, null, "p").copy(duration_tick = 3840L),
        note("m0n1", 0, 3840, 67, 2, 3, 2, "i").copy(duration_tick = 3840L),
        note("m0n2", 0, 7680, 69, 2, 5, 1, "m").copy(duration_tick = 3840L),
        note("m0n3", 0, 11520, 71, 2, 7, 3, "a").copy(duration_tick = 960L),
        note("m0n4", 0, 12480, 72, 2, 8, 2, "i").copy(duration_tick = 960L),
        note("m0n5", 0, 13440, 74, 2, 10, 1, "m").copy(duration_tick = 960L),
        restEvent("m0r128", 0, 14400, 120L),
        restEvent("m0r256", 0, 14520, 60L),
        restEvent("m0r512", 0, 14580, 30L),
        restEvent("m0r1024a", 0, 14610, 15L),
        restEvent("m0r1024b", 0, 14625, 15L),
        note("m0n6", 0, 14640, 76, 2, 12, 3, "a").copy(duration_tick = 480L),
        note("m0n7", 0, 15120, 77, 2, 13, 1, "p").copy(duration_tick = 240L),
    )
    return VisualCase(
        id = "27-short-rests",
        title = "128–1024 分时值：短休止符字形与五到八层符尾",
        why = "128 分及更短休止符不能退回六十四分/四分；五到八层符尾要画出；短休止符原点仍在中线",
        score = scoreOf(
            "27-short-rests",
            listOf(measure(0, events, duration = 15360L)),
            ticksPerQuarter = 3840,
        ),
        expectedPrintedEvents = 13,
    )
}

private fun pureStaffCase(): VisualCase {
    // L-D4 纯五线谱重排：20 小节 × 8 个八分音符，NONE 层级只留五线谱。
    // 横向断行与双谱表相同（约 4 小节/行），但行高只剩 4 space，行距与分页按纯谱重算。
    val measures = (0 until 20).map { measureIndex ->
        val events = (0 until 8).map { noteIndex ->
            val midi = 64 + (measureIndex * 3 + noteIndex * 2) % 13
            note(
                "m${measureIndex}e$noteIndex",
                measureIndex,
                onset = noteIndex * EIGHTH,
                midi = midi,
                string = 2,
                fret = (midi - 64) % 7,
                left = 1,
                right = "i",
            ).copy(duration_tick = EIGHTH)
        }
        measure(measureIndex, events)
    }
    return VisualCase(
        id = "28-pure-staff",
        title = "纯五线谱重排：NONE 不占六线谱竖向空间（L-D4）",
        why = "NONE 行高只剩 4 space、每页装更多行；横向断行与 event_x 不得随层级变化",
        score = scoreOf("28-pure-staff", measures),
        annotation = AnnotationLevel.NONE,
        expectedPrintedEvents = 20 * 8,
    )
}

private fun arcStackCase(): VisualCase {
    // L-D6c 补记二：两条嵌套连音线（m0）+ 两条同端点连音线（m1）。
    // 全部符干向下，弧都在上方，便于看错层；端点仍必须贴着符头。
    val outerSlur = note("m0e0", 0, 0, 67, 1, 3, 3, "p", slurIds = listOf("s-outer"))
        .copy(stem_direction = StemDirection.DOWN)
    val m0e1 = note(
        "m0e1", 0, 480, 71, 1, 7, 4, null, slurIds = listOf("s-outer", "s-inner"),
    ).copy(stem_direction = StemDirection.DOWN)
    val m0e2 = note(
        "m0e2", 0, 960, 69, 1, 5, 3, null, slurIds = listOf("s-inner", "s-outer"),
    ).copy(stem_direction = StemDirection.DOWN)
    val m0e3 = note("m0e3", 0, 1440, 67, 1, 3, 2, null, slurIds = listOf("s-outer"))
        .copy(stem_direction = StemDirection.DOWN)
    val m0 = measure(0, listOf(outerSlur, m0e1, m0e2, m0e3))

    val m1e0 = note("m1e0", 1, 0, 67, 1, 3, 3, "p").copy(stem_direction = StemDirection.DOWN)
    val m1e1 = note(
        "m1e1", 1, 480, 69, 1, 5, 4, null, slurIds = listOf("s-dup-a", "s-dup-b"),
    ).copy(stem_direction = StemDirection.DOWN)
    val m1e2 = note(
        "m1e2", 1, 960, 71, 1, 7, 2, null, slurIds = listOf("s-dup-a", "s-dup-b"),
    ).copy(stem_direction = StemDirection.DOWN)
    val m1e3 = note("m1e3", 1, 1440, 67, 1, 3, 3, null).copy(stem_direction = StemDirection.DOWN)
    val m1 = measure(1, listOf(m1e0, m1e1, m1e2, m1e3))

    return VisualCase(
        id = "29-arc-stack",
        title = "多弧错层：嵌套连音线与同端点连音线",
        why = "嵌套时长弧要让到短弧外侧，同端点两条弧不能重合；端点仍贴符头，不能把行高撑出页边",
        score = scoreOf(
            "29-arc-stack",
            listOf(m0, m1),
            slurs = listOf(
                Slur("s-outer", "m0e0", "m0e3", SlurKind.LEGATO),
                Slur("s-inner", "m0e1", "m0e2", SlurKind.LEGATO),
                Slur("s-dup-a", "m1e1", "m1e2", SlurKind.LEGATO),
                Slur("s-dup-b", "m1e1", "m1e2", SlurKind.LEGATO),
            ),
        ),
        expectedPrintedEvents = 8,
    )
}

private fun tabArcsCase(): VisualCase {
    // L-D15：六线谱自己的 H/P/sl. 弧与延音线。左手/右手字母都在中间带，
    // 六线谱弧必须另占一条带，不能压到指法、弦线或品位数字。
    val m0 = measure(
        0,
        listOf(
            note("m0e0", 0, 0, 48, 5, 3, 1, "p", slurIds = listOf("s-h")),
            note("m0e1", 0, 480, 50, 5, 5, 3, null, slurIds = listOf("s-h", "s-p")),
            note("m0e2", 0, 960, 48, 5, 3, 1, null, slurIds = listOf("s-p", "s-s")),
            note("m0e3", 0, 1440, 50, 5, 5, 3, null, slurIds = listOf("s-s")),
        ),
    )
    val m1 = measure(
        1,
        listOf(
            note(
                "m1e0", 1, 0, 62, 2, 3, 2, "p",
                tie = TieState(is_tie_start = true, is_tie_stop = false, tie_group_id = "t-tab"),
            ),
            note(
                "m1e1", 1, 480, 62, 2, 3, 2, null,
                tie = TieState(is_tie_start = false, is_tie_stop = true, tie_group_id = "t-tab"),
            ),
            note("m1e2", 1, 960, 64, 2, 5, 4, "i"),
            note("m1e3", 1, 1440, 60, 2, 1, 1, "m"),
        ),
    )
    return VisualCase(
        id = "30-tab-arcs",
        title = "六线谱自身连音/延音：H/P/sl. 与 TAB 侧弧带",
        why = "TAB 弧必须画在六线谱首线之上的专用带，H/P/sl. 在弧内且只出一次；不能压到左右手或数字",
        score = scoreOf(
            "30-tab-arcs",
            listOf(m0, m1),
            slurs = listOf(
                Slur("s-h", "m0e0", "m0e1", SlurKind.HAMMER_ON),
                Slur("s-p", "m0e1", "m0e2", SlurKind.PULL_OFF),
                Slur("s-s", "m0e2", "m0e3", SlurKind.SLIDE),
            ),
        ),
        expectedPrintedEvents = 8,
    )
}

private fun chordSymbolCase(): VisualCase {
    // L-D16：和弦名在五线谱之上，左边缘锚 event_x；含转位/长名，检验不压符头且能叠层。
    val m0 = measure(
        0,
        listOf(
            note("m0e0", 0, 0, 60, 2, 1, 1, "p"),
            note("m0e1", 0, 480, 64, 2, 3, 3, "i"),
            note("m0e2", 0, 960, 67, 2, 3, 3, "m"),
            note("m0e3", 0, 1440, 72, 1, 0, null, "a"),
        ),
    )
    val m1 = measure(
        1,
        listOf(
            note("m1e0", 1, 0, 53, 5, 3, 1, "p"),
            note("m1e1", 1, 480, 57, 4, 3, 2, "i"),
            note("m1e2", 1, 960, 60, 3, 3, 3, "m"),
            note("m1e3", 1, 1440, 64, 2, 3, 4, "a"),
        ),
    )
    return VisualCase(
        id = "31-chord-symbols",
        title = "和弦名：C / Am / F#m7b5/E / Dm7 / G7 / C",
        why = "和弦名在五线谱之上，左边缘锚 event_x、不压符头；长转位名不裁剪，同列重叠时向上叠层",
        score = scoreOf(
            "31-chord-symbols",
            listOf(m0, m1),
            harmonies = listOf(
                HarmonyMark(0, 0L, "C", PitchStep.C, 0, "major"),
                HarmonyMark(0, 960L, "Am", PitchStep.A, 0, "minor"),
                HarmonyMark(1, 0L, "F#m7b5/E", PitchStep.F, 1, "half-diminished", bass_step = PitchStep.E, bass_alter = 0),
                HarmonyMark(1, 480L, "Dm7", PitchStep.D, 0, "minor-seventh"),
                HarmonyMark(1, 960L, "G7", PitchStep.G, 0, "dominant"),
                HarmonyMark(1, 1440L, "C", PitchStep.C, 0, "major"),
            ),
        ),
        expectedPrintedEvents = 8,
    )
}

/**
 * 32. 仅六线谱（整改 A-2）：8 小节 × 8 个八分音符，只留六线谱。
 * 最怕画错成：五线谱线/谱号/符头/符干仍冒出来；六线谱仍占「五线谱 + gap」的高度；
 * 弦名/小节号/TAB 节奏/品位数字在重排后丢失；横向断行或 event_x 改变。
 */
private fun tabOnlyCase(): VisualCase {
    // 8 小节 × 8 个八分音符；纯六线谱行高只有六线谱高，固定视口要能装进一页。
    val measures = (0 until 8).map { measureIndex ->
        val events = (0 until 8).map { noteIndex ->
            val midi = 64 + (measureIndex * 3 + noteIndex * 2) % 13
            note(
                "m${measureIndex}e$noteIndex",
                measureIndex,
                onset = noteIndex * EIGHTH,
                midi = midi,
                string = 2,
                fret = (midi - 64) % 7,
                left = 1,
                right = "i",
            ).copy(duration_tick = EIGHTH)
        }
        measure(measureIndex, events)
    }
    return VisualCase(
        id = "32-tab-only",
        title = "仅六线谱：隐藏五线谱并按其高度重排（A-2）",
        why = "不画五线谱线/谱号/符头/谱号，只留弦线、品位数字、TAB 节奏；行高为六线谱高，横向断行不变",
        score = scoreOf("32-tab-only", measures),
        annotation = AnnotationLevel.TAB_ONLY,
        expectedPrintedEvents = 8 * 8,
    )
}

/**
 * 33. 三连音 `3`（整改 A-2）：m0 成杠的八分三连音 + 普通八分 + 四分 + 八分；
 * m1 未成杠的四分三连音 + 两个四分。契约没有连音字段，只能按 duration 推断；
 * 最怕画错成：普通三个等时值音被误标 3、三连音 3 只在五线谱或只在 TAB、或漏标。
 */
private fun tabTripletCase(): VisualCase {
    val m0 = measure(
        0,
        listOf(
            note("m0e0", 0, 0, 64, 1, 0, null, "p").copy(duration_tick = 160L, beam_group_id = "trip"),
            note("m0e1", 0, 160, 65, 2, 1, 1, "i").copy(duration_tick = 160L, beam_group_id = "trip"),
            note("m0e2", 0, 320, 67, 3, 0, null, "m").copy(duration_tick = 160L, beam_group_id = "trip"),
            note("m0e3", 0, 480, 67, 2, 3, 2, "i").copy(duration_tick = 240L, beam_group_id = "plain"),
            note("m0e4", 0, 720, 69, 2, 5, 3, "m").copy(duration_tick = 240L, beam_group_id = "plain"),
            note("m0e5", 0, 960, 71, 1, 0, null, "a").copy(duration_tick = 240L, beam_group_id = "plain"),
            note("m0e6", 0, 1200, 72, 1, 1, 1, "p").copy(duration_tick = 480L),
            note("m0e7", 0, 1680, 71, 2, 7, 3, "i").copy(duration_tick = 240L),
        ),
    )
    val m1 = measure(
        1,
        listOf(
            note("m1e0", 1, 0, 64, 2, 0, null, "p").copy(duration_tick = 320L),
            note("m1e1", 1, 320, 65, 2, 1, 1, "i").copy(duration_tick = 320L),
            note("m1e2", 1, 640, 67, 3, 0, null, "m").copy(duration_tick = 320L),
            note("m1e3", 1, 960, 67, 2, 3, 2, "i").copy(duration_tick = 480L),
            note("m1e4", 1, 1440, 69, 2, 5, 3, "a").copy(duration_tick = 480L),
        ),
    )
    return VisualCase(
        id = "33-tab-triplet",
        title = "三连音 3：成杠的八分与未成杠的四分（A-2）",
        why = "三连音在五线谱与六线谱两侧各标 3；普通三个等时值音不误标；成杠组仍正常画符杠",
        score = scoreOf("33-tab-triplet", listOf(m0, m1)),
        expectedPrintedEvents = 13,
    )
}

private fun dynamicsCase(): VisualCase {
    val m0 = measure(
        0,
        listOf(
            note("m0e0", 0, 0, 64, 2, 0, null, "p").copy(dynamics = "p"),
            note("m0e1", 0, 480, 67, 2, 3, 2, "i"),
            note("m0e2", 0, 960, 64, 2, 0, null, "p").copy(dynamics = "mf"),
            note("m0e3", 0, 1440, 60, 2, 1, 1, "m"),
        ),
    )
    val chordLow = note("m1e1l", 1, 480, 55, 4, 5, 2, "m", chord = "m1-chord")
        .copy(dynamics = "mp")
    val chordHigh = note("m1e1h", 1, 480, 64, 1, 0, null, "i", chord = "m1-chord")
        .copy(dynamics = "mp")
    val m1 = measure(
        1,
        listOf(
            note("m1e0", 1, 0, 64, 2, 0, null, "p").copy(dynamics = "f"),
            chordHigh,
            chordLow,
            note("m1e2", 1, 960, 67, 2, 3, 2, "i"),
            restEvent("m1r", 1, 1440, QUARTER),
        ),
    )
    return VisualCase(
        id = "23-dynamics",
        title = "力度记号：六线谱下方、整行 pima 之下",
        why = "同列同值只画一次；力度排在 pima 行之下、不压指法、不越出本行下留白",
        score = scoreOf("23-dynamics", listOf(m0, m1)),
        expectedPrintedEvents = 9,
    )
}

// ── Score 构造 ──────────────────────────────────────────────────────────

private fun note(
    noteId: String,
    measureIndex: Int,
    onset: Long,
    midi: Int,
    string: Int,
    fret: Int,
    left: Int?,
    right: String?,
    chord: String? = null,
    tie: TieState? = null,
    slurIds: List<String> = emptyList(),
    accidental: AccidentalDisplay? = null,
): Event {
    val pitch = Pitch(midi)
    val classIndex = pitch.pitchClass
    return Event(
        note_id = noteId,
        measure_index = measureIndex,
        voice_index = 0,
        staff_index = 0,
        onset_tick = onset,
        duration_tick = QUARTER,
        pitch_midi = midi,
        pitch_name = pitch.fullName,
        step = PITCH_STEPS[classIndex],
        alter = if (classIndex in SHARP_PITCH_CLASSES) 1 else 0,
        octave = pitch.octave,
        accidental_display = accidental,
        is_rest = false,
        is_grace = false,
        grace_steal_time = null,
        chord_id = chord,
        tie = tie,
        slur_ids = slurIds,
        articulations = emptyList(),
        ornaments = emptyList(),
        techniques = null,
        dynamics = null,
        velocity = null,
        stem_direction = null,
        beam_group_id = null,
        string_id = string,
        fret = fret,
        left_finger = left,
        right_finger = right,
        fingering_confidence = null,
        fingering_source = null,
        review_status = null,
    )
}

/** 休止符：音高/弦品/左右手字段全部清空，只保留时值与小节位置。 */
private fun restEvent(
    noteId: String,
    measureIndex: Int,
    onset: Long,
    duration: Long,
): Event = note(noteId, measureIndex, onset, 64, 1, 0, null, null).copy(
    duration_tick = duration,
    is_rest = true,
    pitch_midi = null,
    pitch_name = null,
    step = null,
    alter = null,
    octave = null,
    string_id = null,
    fret = null,
    left_finger = null,
    right_finger = null,
)

/** 装饰音：0 tick 的小音符，音高/弦品与主音同源；视觉用例只关心字形几何。 */
private fun graceNote(
    noteId: String,
    measureIndex: Int,
    onset: Long,
    midi: Int,
    string: Int,
    fret: Int,
    left: Int?,
    right: String?,
): Event = note(noteId, measureIndex, onset, midi, string, fret, left, right).copy(
    is_grace = true,
    duration_tick = 0L,
    grace_steal_time = null,
)

private fun measure(index: Int, events: List<Event>, duration: Long = BAR): Measure = Measure(
    measure_index = index,
    number = "${index + 1}",
    start_tick = index * duration,
    duration_ticks = duration,
    voices = listOf(Voice(voice_index = 0, part_id = PART_ID, staff_index = 0, events = events)),
)

/** 多声部小节：voices 的下标即 voice_index（三声部 L-D10 用例）。 */
private fun measureWithVoices(
    index: Int,
    voices: List<List<Event>>,
    duration: Long = BAR,
): Measure = measure(index, voices.firstOrNull().orEmpty()).copy(
    voices = voices.mapIndexed { voiceIndex, events ->
        Voice(voice_index = voiceIndex, part_id = PART_ID, staff_index = 0, events = events)
    },
)

private fun scoreOf(
    id: String,
    measures: List<Measure>,
    playback: PlaybackStructure = PlaybackStructure(emptyList(), emptyList(), emptyList()),
    slurs: List<Slur> = emptyList(),
    keySignatures: List<KeySignature> = emptyList(),
    timeSignatures: List<TimeSignature> = listOf(TimeSignature(measure_index = 0, beats = 4, beat_type = 4)),
    ticksPerQuarter: Int = TPQ,
    harmonies: List<HarmonyMark> = emptyList(),
): Score = Score(
    version = CONTRACT_VERSION,
    score_id = id,
    score_revision = REVISION,
    meta = ScoreMeta(title = id, composer = "T-0306 visual", arranger = null, copyright = null, source_note = null),
    source = ScoreSource(
        provenance = SourceProvenance.MANUAL,
        type = SourceType.MANUAL,
        source_file_ref = null,
        musicxml_version = null,
        raw_assets = emptyList(),
    ),
    tuning = ModelTuning.Standard.toContractTuning(tuningId = "standard"),
    capo = 0,
    ticks_per_quarter = ticksPerQuarter,
    parts = listOf(Part(part_id = PART_ID, name = "Guitar", instrument = "classical_guitar", staff_count = 1)),
    measures = measures,
    playback_map = playback,
    slurs = slurs,
    tempo_map = emptyList(),
    key_signatures = keySignatures,
    time_signatures = timeSignatures,
    rehearsal_marks = emptyList(),
    revision_history = emptyList(),
    unparsed_nodes = emptyList(),
    harmonies = harmonies,
)

/** 指法未就绪：空候选。排版契约允许这种输入先出谱骨架（真实链路里 A1 求解器还没接）。 */
private fun emptyFingering(score: Score): FingeringResult = FingeringResult(
    version = CONTRACT_VERSION,
    timeline_revision = score.score_revision,
    algo_version = "visual/empty-fingering",
    locked_note_ids = emptySet(),
    candidate_count = 0,
    selected_candidate_rank = 0,
    candidates = emptyList(),
    unsolvable = emptyList(),
)

// ── 渲染 ────────────────────────────────────────────────────────────────

private fun renderAll(cases: List<VisualCase>, outDir: File): List<RenderedCase> {
    outDir.mkdirs()
    val font = SkiaMusicFont.loadBundled()
    println("视觉回归基线：${cases.size} 用例，视口 ${VIEW_W}×${VIEW_H}，字体 ${font.musicFamily}/${font.textFamily}")
    val rendered = cases.map { case ->
        val result = renderCase(case, font)
        val file = File(outDir, "${case.id}.png")
        file.writeBytes(result.pngBytes)
        println(
            "  ${case.id.padEnd(20)} ${result.layout.system_count} 行  " +
                "${result.image.width}×${result.image.height}  " +
                "${result.pngBytes.size / 1024} KB  字形 ${result.glyphCounts.values.sum()}",
        )
        result
    }
    writeManifest(outDir, rendered)
    return rendered
}

private fun renderCase(case: VisualCase, font: SkiaMusicFont): RenderedCase {
    val timeline = ScoreSemantics.expand(case.score)
    val viewport = Viewport(
        width_px = VIEW_W.toDouble(),
        height_px = VIEW_H.toDouble(),
        orientation = Orientation.PORTRAIT,
        scale = 1.0,
    )
    val layout = ScoreLayoutEngine(case.rules, case.annotation).build(
        score = case.score,
        timeline = timeline,
        fingering = emptyFingering(case.score),
        vp = viewport,
        mode = case.mode,
        opts = LayoutOptions(),
    )
    check(layout.pages.size == 1) {
        "${case.id} 固定视口下应只有一页，实际 ${layout.pages.size} 页；" +
            "请缩短用例或调整视口（基线必须 800×1000）"
    }

    val page = layout.pages[0]
    val (surface, canvas) = SkiaRenderTarget.rasterSurface(VIEW_W, VIEW_H)
    val target = SkiaRenderTarget(canvas, font)
    val renderer = ScoreRenderer(RenderRules.PRINT, font)
    val transform = Transform(scale_x = 1.0, scale_y = 1.0, translate_x = 0.0, translate_y = 0.0)
    renderer.withTarget(target) {
        for (system in page.systems) renderer.draw(system, transform)
    }
    val png = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes
        ?: error("${case.id} PNG 编码失败")
    val image = ImageIO.read(ByteArrayInputStream(png)) ?: error("${case.id} PNG 解码失败")

    val glyphs = page.systems.flatMap { it.glyphs }
    val counts = glyphs.groupingBy { it.kind }.eachCount().toSortedMap()
    return RenderedCase(case, timeline, layout, counts, glyphs, image, png)
}

private fun writeManifest(outDir: File, rendered: List<RenderedCase>) {
    val text = buildString {
        appendLine("# T-0306 视觉基线清单（由 :ui:preview:visualBaseline 生成）")
        appendLine("# 视口 ${VIEW_W}×${VIEW_H}，scale=1.0，字体 Bravura；线距 1.50 mm（10 号用例 2.88 mm）")
        for (result in rendered) {
            val case = result.case
            val kinds = result.glyphCounts.entries.joinToString(",") { "${it.key}=${it.value}" }
            appendLine(
                "${case.id}\t${result.image.width}x${result.image.height}\t" +
                    "systems=${result.layout.system_count}\t" +
                    "timeline=${result.timeline.events.size}\t" +
                    "glyphs=${result.glyphCounts.values.sum()}\t$kinds\t${case.title}",
            )
        }
    }
    File(outDir, "manifest.txt").writeText(text)
}

// ── 比对 ────────────────────────────────────────────────────────────────

private fun checkAll(
    cases: List<VisualCase>,
    baselineDir: File,
    actualDir: File,
    diffDir: File,
): Int {
    actualDir.mkdirs()
    diffDir.mkdirs()
    val font = SkiaMusicFont.loadBundled()
    println("视觉回归：${cases.size} 用例，视口 ${VIEW_W}×${VIEW_H}，字体 ${font.musicFamily}/${font.textFamily}")
    println(
        "判据：单通道差 > $PIXEL_DELTA 记为差异；全图差异 ≤ ${"%.4f".format(MAX_CHANGED_RATIO * 100)}%" +
            "、平均差 ≤ $MAX_MEAN_DIFF、16×16 分块差异 ≤ ${"%.0f".format(MAX_BLOCK_RATIO * 100)}%",
    )
    var failures = 0
    for (case in cases) {
        val baselineFile = File(baselineDir, "${case.id}.png")
        if (!baselineFile.isFile) {
            println("  ✗ ${case.id.padEnd(20)} 基线不存在：${baselineFile.path}")
            failures++
            continue
        }
        val rendered = renderCase(case, font)
        val actualFile = File(actualDir, "${case.id}.png")
        actualFile.writeBytes(rendered.pngBytes)
        // 结构自检：先确认这张图确实画出了本用例要考的字形，避免「基线本身就是错的」。
        val structural = structuralProblems(case, rendered)
        val baseline = ImageIO.read(baselineFile) ?: error("读不了基线：${baselineFile.path}")
        val diffFile = File(diffDir, "${case.id}.diff.png")
        val result = compare(baseline, rendered.image, diffFile)
        val ok = result.passed && structural.isEmpty()
        if (!ok) failures++
        val marker = if (ok) "✓" else "✗"
        println(
            "  $marker ${case.id.padEnd(20)} 差异 ${"%7.4f".format(result.changedRatio * 100)}%  " +
                "(${result.changedPixels} px)  平均 ${"%6.4f".format(result.meanDiff)}  " +
                "最大分块 ${"%5.1f".format(result.maxBlockRatio * 100)}%  " +
                "字形 ${rendered.glyphCounts.values.sum()}",
        )
        if (!result.passed) {
            println("      ${result.failure}  差异图：${diffFile.path}")
        }
        if (structural.isNotEmpty()) {
            println("      字形分布：${rendered.glyphCounts.entries.joinToString { "${it.key}=${it.value}" }}")
        }
        structural.forEach { println("      结构自检未过：$it") }
    }
    println()
    if (failures == 0) {
        println("视觉回归通过：${cases.size}/${cases.size} 用例在阈值内")
    } else {
        println("视觉回归失败：$failures/${cases.size} 用例超出阈值或结构自检未过")
        println("差异图目录：${diffDir.path}")
    }
    return if (failures == 0) 0 else 1
}

private fun structuralProblems(case: VisualCase, rendered: RenderedCase): List<String> {
    val problems = ArrayList<String>()
    val counts = rendered.glyphCounts
    val printed = rendered.layout.pages.sumOf { page -> page.systems.sumOf { it.event_x.size } }
    case.expectedPrintedEvents?.let {
        if (printed != it) problems += "印出事件数 $printed ≠ 预期 $it（只印一遍/和弦列）"
    }
    case.expectedTimelineEvents?.let {
        if (rendered.timeline.events.size != it) {
            problems += "时间轴事件数 ${rendered.timeline.events.size} ≠ 预期 $it（反复展开）"
        }
    }
    fun fretTexts(): List<String> = rendered.glyphs.filter { it.kind == "fret_number" }.map { it.text ?: "" }
    when (case.id) {
        "01-open-string" -> {
            if (fretTexts().size != 4 || fretTexts().any { it != "0" }) problems += "应有 4 个品位数字 0"
            if ((counts["left_finger"] ?: 0) < 4) problems += "应有 4 个左手圈号"
            if ((counts["right_finger"] ?: 0) < 4) problems += "应有 4 个右手 pima"
        }
        "02-high-position" -> {
            if (fretTexts().size != 3 || fretTexts().any { it.length != 2 }) {
                problems += "应有 3 个两位数品位（实际 ${fretTexts()}）"
            }
        }
        "03-full-barre" -> {
            // 六根弦的品位数字是第 4 级，必须全部保留；圈号/pima 是第 5/6 级，
            // 在极端拥挤时按 VerticalAvoidance 的设计被丢弃（本用例正是要钉住这个现状）。
            if (fretTexts().size != 6 || fretTexts().any { it != "5" }) problems += "应有 6 个品位数字 5"
            if ((counts["left_finger"] ?: 0) < 1) problems += "至少应保留 1 个左手圈号"
        }
        "04-partial-barre" -> {
            if (fretTexts().size != 3 || fretTexts().any { it != "7" }) problems += "应有 3 个品位数字 7"
            if ((counts["left_finger"] ?: 0) < 1) problems += "至少应保留 1 个左手圈号"
        }
        "05-chord" -> {
            if ((counts["notehead"] ?: 0) < 4) problems += "应有 4 个符头"
            if ((counts["ledger_line"] ?: 0) < 3) problems += "低位和弦应有加线"
            if ((counts["left_finger"] ?: 0) < 1) problems += "至少应保留 1 个左手圈号"
        }
        "06-ledger-lines" -> {
            if ((counts["ledger_line"] ?: 0) < 3) problems += "C4/A3 至少应有 3 条加线"
            if ((counts["right_finger"] ?: 0) < 3) problems += "三个音都应有右手 pima"
        }
        "07-cross-bar-tie" -> {
            val tieStart = rendered.timeline.events.first { it.note_id == "m3e3" }
            val tieStop = rendered.timeline.events.first { it.note_id == "m4e0" }
            val xStart = rendered.layout.eventX(tieStart.linear_index)
            val xStop = rendered.layout.eventX(tieStop.linear_index)
            fun systemOf(x: Double): Int? {
                for (page in rendered.layout.pages) {
                    for (system in page.systems) {
                        if (system.event_x.any { abs(it - x) < 1e-9 }) return system.system_index
                    }
                }
                return null
            }
            val startSystem = systemOf(xStart)
            val stopSystem = systemOf(xStop)
            if (startSystem == null || stopSystem == null || startSystem != stopSystem) {
                problems += "延音链两端不在同一 system（$startSystem vs $stopSystem，设计上必须同行）"
            }
            if ((counts["right_finger"] ?: 0) >= printed) {
                problems += "延音终点不应画右手 pima（实际 ${counts["right_finger"]}/$printed）"
            }
            if ((counts["tie"] ?: 0) != 1) {
                problems += "应有 1 条延音弧（m3 末音 → m4 首音），实际 ${counts["tie"] ?: 0}"
            }
        }
        "08-slurs" -> {
            // 4 个音里只有源音有右手 p；后三个是滑/击/勾的目标音，F-03 要求为空。
            if ((counts["right_finger"] ?: 0) != 1) {
                problems += "连音目标音不应画右手 pima（实际 ${counts["right_finger"]} 个，应为 1）"
            }
            if ((counts["slur"] ?: 0) != 3) {
                problems += "应有 3 条连音弧（滑音/击弦/勾弦），实际 ${counts["slur"] ?: 0}"
            }
        }
        "13-slur-across-systems" -> {
            if (rendered.layout.system_count < 2) {
                problems += "跨行用例必须至少 2 个 system（实际 ${rendered.layout.system_count}）"
            }
            val startIndex = rendered.timeline.events.first { it.note_id == "m4e0" }.linear_index
            val stopIndex = rendered.timeline.events.first { it.note_id == "m6e3" }.linear_index
            val slurs = rendered.glyphs.filter { it.kind == "slur" }
            if (slurs.size < 2) {
                problems += "跨行连音线应拆成至少 2 段半弧（实际 ${slurs.size}）"
            }
            if (slurs.none { it.event_linear_index == startIndex }) {
                problems += "缺少挂在起点事件 $startIndex 上的起点半弧"
            }
            if (slurs.none { it.event_linear_index == stopIndex }) {
                problems += "缺少挂在终点事件 $stopIndex 上的终点半弧"
            }
        }
        "09-repeats" -> {
            val printed = rendered.layout.pages.sumOf { p -> p.systems.sumOf { it.event_x.size } }
            if (rendered.timeline.events.size != printed * 2) {
                problems += "时间轴 ${rendered.timeline.events.size} 个事件、谱面印 $printed 个；应为 2:1"
            }
        }
        "10-performance" -> {
            if (case.rules.staff_space_mm != 2.88) problems += "演奏模式线距应为 2.88 mm"
            if (case.mode != LayoutMode.PERFORMANCE) problems += "应为 PERFORMANCE 分页"
        }
        "11-accidentals" -> {
            val accidentals = rendered.glyphs
                .filter { it.kind == "accidental" }
                .map { it.text }
            if (accidentals.size != 4) {
                problems += "应有 4 个临时记号（实际 ${accidentals.size}）"
            }
            if (!accidentals.containsAll(listOf("sharp", "flat", "natural"))) {
                problems += "应含 sharp/flat/natural 三种记号（实际 $accidentals）"
            }
            if ((counts["notehead"] ?: 0) != 4) problems += "应有 4 个符头"
        }
        "14-dots" -> {
            // 9 个点：m0 1+1+2=4，m1 休止符点+单点=2，m2 1+0+1+1=3。
            if ((counts["dot"] ?: 0) != 9) {
                problems += "应有 9 个附点（实际 ${counts["dot"] ?: 0}）"
            }
            if ((counts["rest"] ?: 0) != 1) problems += "应有 1 个休止符"
            if ((counts["notehead"] ?: 0) != 9) problems += "应有 9 个符头"
        }
        "12-rhythm" -> {
            // 全音符没有符干；二分/十六分/八分/四分都应只画一根符干（同列和弦共享）。
            val openHeads = rendered.glyphs.count {
                it.kind == "notehead" && (it.text == "half" || it.text == "whole")
            }
            if (openHeads != 3) problems += "应有 3 个空心符头（全音符 1 + 二分 2），实际 $openHeads"
            if ((counts["stem"] ?: 0) != 11) {
                problems += "应有 11 根符干（全音符 0，其余每列 1 根），实际 ${counts["stem"] ?: 0}"
            }
            if ((counts["beam"] ?: 0) != 3) {
                problems += "应有 3 条符杠（十六分 2 层 + 八分 1 层），实际 ${counts["beam"] ?: 0}"
            }
            if ((counts["flag"] ?: 0) != 2) {
                problems += "应有 2 个逐音符尾（两个未成杠的八分），实际 ${counts["flag"] ?: 0}"
            }
        }
        "17-dense-sixteenths" -> {
            if (fretTexts().size != 32 || fretTexts().any { it.length != 2 }) {
                problems += "应有 32 个两位数品位数字（实际 ${fretTexts().size} 个，示例 ${fretTexts().take(8)}）"
            }
            if ((counts["stem"] ?: 0) != 32) problems += "应有 32 根符干"
            if ((counts["beam"] ?: 0) < 16) problems += "八组十六分至少 16 条符杠（两层）"
            if ((counts["left_finger"] ?: 0) < 32) problems += "密集 16 分的左手圈号不应被大量丢弃"
        }
        "18-three-voices" -> {
            if ((counts["notehead"] ?: 0) != 24) problems += "两个小节各 12 个音，应有 24 个符头"
            if (fretTexts().size != 24) problems += "三声部 24 个品位数字都应有"
            // L-D11：拍点列 v0(melody)+v2(bass) 各一根符干（4 拍 × 2 × 2 小节 = 16），
            // 拍间 v1(inner) 八分各一根（4 × 2 = 8）；v1 未成杠的八分各有一个符尾。
            if ((counts["stem"] ?: 0) != 24) {
                problems += "三声部应有 24 根符干（拍点 16 + 拍间 8），实际 ${counts["stem"] ?: 0}"
            }
            if ((counts["flag"] ?: 0) != 8) {
                problems += "三声部拍间 8 个八分应各有一个符尾，实际 ${counts["flag"] ?: 0}"
            }
            val distinctPerSystem = rendered.layout.pages.sumOf { page ->
                page.systems.sumOf { it.event_x.toSet().size }
            }
            if (distinctPerSystem != 16) {
                problems += "每小节 4 个拍点列 + 4 个拍间列，两小节应共 16 个不同 x（实际 $distinctPerSystem）"
            }
        }
        "19-chord-accidentals" -> {
            if ((counts["accidental"] ?: 0) != 8) {
                problems += "两个和弦各 4 个记号，应有 8 个临时记号（实际 ${counts["accidental"] ?: 0}）"
            }
            val accidentalXs = rendered.glyphs.filter { it.kind == "accidental" }.map { it.x }.toSet()
            if (accidentalXs.size != 4) {
                problems += "两对二度应形成 4 个不同记号 x（低音原位 + 高音左移），实际 ${accidentalXs.size}"
            }
            if ((counts["notehead"] ?: 0) != 16) problems += "应有 16 个符头"
            if (fretTexts().size != 16) problems += "应有 16 个品位数字"
        }
        "21-three-voice-offset" -> {
            if ((counts["notehead"] ?: 0) != 6) problems += "应有 6 个符头"
            if ((counts["stem"] ?: 0) != 6) problems += "同 onset 三声部应各有一根符干（共 6 根）"
            if (fretTexts().size != 6) problems += "三声部 6 个品位数字都应有"
            val rules = rendered.case.rules
            val width = rules.notehead_width_spaces * rules.space_px
            val baseIndex = rendered.timeline.events.first { it.note_id == "m0v2e0" }.linear_index
            val baseX = rendered.layout.eventX(baseIndex)
            val firstHeads = rendered.glyphs.filter { glyph ->
                glyph.kind == "notehead" && (
                    abs(glyph.x + glyph.width / 2.0 - baseX) < 1e-6 ||
                        abs(glyph.x + glyph.width / 2.0 - (baseX + width)) < 1e-6
                    )
            }
            if (firstHeads.size != 3) {
                problems += "首列应有 3 个符头（实际 ${firstHeads.size}）"
            }
            if (firstHeads.map { it.y }.toSet().size != 3) {
                problems += "首列三声部应各有自己的 y"
            }
            val shifted = firstHeads.count {
                abs(it.x + it.width / 2.0 - (baseX + width)) < 1e-6
            }
            if (shifted != 1) {
                problems += "首列应只有较高的同向上声部右移一个符头宽（实际 $shifted 个）"
            }
        }
        "22-grace-beamed-chords" -> {
            if ((counts["grace_slash"] ?: 0) != 2) {
                problems += "两个装饰音声部应各有一条斜杠（实际 ${counts["grace_slash"] ?: 0}）"
            }
            if ((counts["stem"] ?: 0) != 6) {
                problems += "应有 6 根符干：装饰音 2 + 成杠和弦 4（实际 ${counts["stem"] ?: 0}）"
            }
            if ((counts["beam"] ?: 0) != 1) {
                problems += "四个八分和弦应合成一条主符杠（实际 ${counts["beam"] ?: 0}）"
            }
            if ((counts["flag"] ?: 0) != 0) {
                problems += "成杠和弦与全音符不应有逐音符尾（实际 ${counts["flag"] ?: 0}）"
            }
        }
        "23-dynamics" -> {
            val dynamics = rendered.glyphs.filter { it.kind == "dynamic" }
            if (dynamics.size != 4) {
                problems += "应有 4 个力度字形（p/mf/f/mp，和弦同列同值去重；实际 ${dynamics.size}）"
            }
            if (dynamics.map { it.text }.toSet() != setOf("p", "mf", "f", "mp")) {
                problems += "力度文本不符（实际 ${dynamics.map { it.text }}）"
            }
            for (page in rendered.layout.pages) {
                for (system in page.systems) {
                    val pimaBottom = system.glyphs
                        .filter { it.kind == "right_finger" }
                        .maxOfOrNull { it.y + it.height }
                    val dynamicTop = system.glyphs
                        .filter { it.kind == "dynamic" }
                        .minOfOrNull { it.y }
                    if (pimaBottom != null && dynamicTop != null && dynamicTop < pimaBottom) {
                        problems += "system ${system.system_index} 的力度压到了 pima 行" +
                            "（力度顶 $dynamicTop < pima 底 $pimaBottom）"
                    }
                    // 力度在本行内容区（六线谱底 y_bottom）之下，由实测撑高的下留白承载。
                    val dynamicBottom = system.glyphs
                        .filter { it.kind == "dynamic" }
                        .maxOfOrNull { it.y + it.height }
                    if (dynamicBottom != null && dynamicBottom <= system.y_bottom) {
                        problems += "system ${system.system_index} 的力度底 $dynamicBottom " +
                            "应落在内容区 y_bottom ${system.y_bottom} 之下"
                    }
                }
            }
        }
        "24-key-time-signature" -> {
            val keys = rendered.glyphs.filter { it.kind == "key_signature" }
            val times = rendered.glyphs.filter { it.kind == "time_signature" }
            if (keys.map { it.text } != listOf("sharp", "sharp", "flat", "flat")) {
                problems += "调号应为行首 2 升 + 第 2 小节 2 降（实际 ${keys.map { it.text }}）"
            }
            if (times.map { it.text } != listOf("4", "4", "3", "4")) {
                problems += "拍号应为行首 4/4 + 第 2 小节 3/4（实际 ${times.map { it.text }}）"
            }
            val system = rendered.layout.system(0)
            val barline = system.glyphs.first { it.kind == "barline" }
            val midKey = keys.filter { it.text == "flat" }
            val midTime = times.filter { it.text == "3" || (it.text == "4" && it.x > barline.x) }
            val mid = (midKey + midTime).sortedBy { it.x }
            if (mid.isEmpty() || mid.first().x <= barline.x) {
                problems += "小节中途的调号/拍号必须在小节线之后（barline=${barline.x}）"
            }
            val m1FirstX = rendered.layout.eventX(4)
            if (mid.any { it.x + it.width >= m1FirstX }) {
                problems += "小节中途的调号/拍号压到了第 2 小节首列（首列 x=$m1FirstX）"
            }
            val clef = system.glyphs.first { it.kind == "clef" }
            if (keys.filter { it.text == "sharp" }.any { it.x < clef.x + clef.width }) {
                problems += "行首调号压到了谱号"
            }
        }
        "25-beam-stubs" -> {
            // 主符杠 7（每组成杠一条）+ 次层全宽 2（m1 的 16-16-8-8 与 8-16-16）+ 短桩 4。
            if ((counts["beam"] ?: 0) != 13) {
                problems += "应有 13 条符杠（主 7 + 次层全宽 2 + 短桩 4），实际 ${counts["beam"] ?: 0}"
            }
            if ((counts["flag"] ?: 0) != 2) problems += "应有 2 个逐音符尾（两个单独的八分）"
            if ((counts["stem"] ?: 0) != 22) problems += "应有 22 根符干"
            if ((counts["notehead"] ?: 0) != 22) problems += "应有 22 个符头"
            val spacePx = case.rules.space_px
            val stemThickness = case.rules.stem_thickness_spaces * spacePx
            val gap = case.rules.beam_stub_gap_spaces * spacePx
            val stubMax = case.rules.beam_stub_width_spaces * spacePx + 1e-6
            val stems = rendered.glyphs.filter { it.kind == "stem" }
            val stubs = rendered.glyphs.filter { it.kind == "beam" && it.width <= stubMax }
            if (stubs.size != 4) {
                problems += "应有 4 根次层短桩（m0 三组 16-8-16/8-16-8/8-8-16），实际 ${stubs.size}"
            }
            for (stub in stubs) {
                val attachRight = stems.any { abs(it.x - stub.x) < 1e-6 }
                val attachLeft = stems.any { abs(it.x + stemThickness - (stub.x + stub.width)) < 1e-6 }
                if (attachRight == attachLeft) {
                    problems += "短桩 x=${stub.x} 应恰好一端接符干"
                    continue
                }
                if (attachRight) {
                    val next = stems.filter { it.x > stub.x + 1e-6 }.minByOrNull { it.x }
                    val remaining = next?.let { it.x - (stub.x + stub.width) }
                    if (remaining == null || remaining < gap - 1e-6) {
                        problems += "向右短桩自由端离下一符干不足 ${gap}px（实际 $remaining）"
                    }
                } else {
                    val prev = stems.filter { it.x < stub.x - 1e-6 }.maxByOrNull { it.x }
                    val remaining = prev?.let { stub.x - (it.x + stemThickness) }
                    if (remaining == null || remaining < gap - 1e-6) {
                        problems += "向左短桩自由端离前一符干不足 ${gap}px（实际 $remaining）"
                    }
                }
            }
        }
        "28-pure-staff" -> {
            if ((counts["string_line"] ?: 0) != 0) problems += "纯五线谱不应有六线谱弦线"
            for (kind in listOf("fret_number", "left_finger", "right_finger", "position")) {
                if ((counts[kind] ?: 0) != 0) problems += "纯五线谱不应有 $kind 字形"
            }
            if ((counts["notehead"] ?: 0) != 20 * 8) {
                problems += "应有 160 个符头，实际 ${counts["notehead"] ?: 0}"
            }
            if ((counts["staff_line"] ?: 0) < 5) problems += "五条谱线必须仍在"
            val staffHeight = case.rules.staff_height_spaces * case.rules.space_px
            val systems = rendered.layout.pages.flatMap { it.systems }
            if (systems.size < 2) problems += "夹具必须跨多行，实际 ${systems.size} 行"
            for (system in systems) {
                val height = system.y_bottom - system.y_top
                if (abs(height - staffHeight) > 1e-6) {
                    problems += "纯五线谱行高应为 $staffHeight，实际 $height（含六线谱空高）"
                }
            }
        }
        "29-arc-stack" -> {
            if ((counts["slur"] ?: 0) != 4) {
                problems += "应有 4 条连音弧（嵌套 2 + 同端点 2），实际 ${counts["slur"] ?: 0}"
            }
            val slurs = rendered.glyphs.filter { it.kind == "slur" }
            val duplicate = slurs.groupBy { it.x to it.width }.values.filter { it.size == 2 }
            if (duplicate.size != 1) {
                problems += "应恰有一对同端点弧（同 x/宽），实际 ${duplicate.size} 对"
            } else if (duplicate.single().distinctBy { it.y to it.height }.size != 2) {
                problems += "同端点的两条弧仍完全重合，没有错层"
            }
        }
        "31-chord-symbols" -> {
            val chords = rendered.glyphs.filter { it.kind == "chord_symbol" }
            if (chords.size != 6) problems += "应有 6 个和弦名，实际 ${chords.size}"
            if (chords.mapNotNull { it.text }.sorted() != listOf("C", "C", "G7", "Am", "Dm7", "F#m7b5/E").sorted()) {
                problems += "和弦名文本不对：${chords.map { it.text }}"
            }
            val topStaffLine = rendered.glyphs
                .filter { it.kind == "staff_line" }
                .minOfOrNull { it.y } ?: 0.0
            for (chord in chords) {
                if (chord.y + chord.height >= topStaffLine) {
                    problems += "和弦名 ${chord.text} 必须在五线谱首线之上"
                }
            }
        }
        "30-tab-arcs" -> {
            val tabSlurs = rendered.glyphs.filter { it.kind == "tab_slur" }
            val tabTies = rendered.glyphs.filter { it.kind == "tab_tie" }
            val labels = rendered.glyphs.filter { it.kind == "tab_technique" }
            if (tabSlurs.size != 3) problems += "应有 3 条 TAB 连音弧，实际 ${tabSlurs.size}"
            if (tabTies.size != 1) problems += "应有 1 条 TAB 延音弧，实际 ${tabTies.size}"
            if (labels.mapNotNull { it.text }.sorted() != listOf("H", "P", "sl.").sorted()) {
                problems += "TAB 技法字母应为 H/P/sl.，实际 ${labels.map { it.text }}"
            }
            val topStringY = rendered.glyphs
                .filter { it.kind == "string_line" }
                .minOf { it.y + it.height / 2.0 }
            for (arc in tabSlurs + tabTies) {
                if (arc.y + arc.height >= topStringY) {
                    problems += "TAB 弧必须整条在六线谱首线之上：弧底=${arc.y + arc.height} 首线=$topStringY"
                }
                if (arc.text == null || !arc.text!!.startsWith("u:")) {
                    problems += "TAB 弧应向上拱，实际 ${arc.text}"
                }
            }
        }
        "32-tab-only" -> {
            for (kind in listOf("staff_line", "clef", "notehead", "stem", "beam", "rest")) {
                if ((counts[kind] ?: 0) != 0) problems += "仅六线谱不应有 $kind 字形"
            }
            if ((counts["string_line"] ?: 0) < 6) problems += "六根弦线必须仍在"
            if ((counts["fret_number"] ?: 0) != 64) {
                problems += "应有 64 个品位数字，实际 ${counts["fret_number"] ?: 0}"
            }
            if ((counts["tab_stem"] ?: 0) == 0) problems += "TAB 自身节奏必须仍在"
            val tabHeight = case.rules.tab_height_spaces * case.rules.space_px
            for (system in rendered.layout.pages.flatMap { it.systems }) {
                val height = system.y_bottom - system.y_top
                if (abs(height - tabHeight) > 1e-6) {
                    problems += "仅六线谱行高应为 $tabHeight，实际 $height（仍含五线谱高度）"
                }
            }
        }
        "33-tab-triplet" -> {
            val markers = rendered.glyphs.filter { it.kind == "tuplet" }
            if (markers.size != 4) {
                problems += "两组三连音应在五线谱/六线谱两侧各标一个 3（实际 ${markers.size}）"
            }
            if (markers.any { it.text != "3" }) {
                problems += "三连音记号文本应为 3，实际 ${markers.map { it.text }}"
            }
            val topStringY = rendered.glyphs
                .filter { it.kind == "string_line" }
                .minOf { it.y + it.height / 2.0 }
            val bottomTabRhythm = rendered.glyphs
                .filter { it.kind in setOf("tab_stem", "tab_flag", "tab_beam") }
                .maxOfOrNull { it.y + it.height } ?: 0.0
            if (markers.none { it.y > bottomTabRhythm }) {
                problems += "六线谱侧的三连音 3 应在 TAB 节奏字形之下"
            }
            if (markers.none { it.y < topStringY }) {
                problems += "五线谱侧的三连音 3 应在六线谱首线之上"
            }
        }
    }
    return problems
}

private fun compare(baseline: BufferedImage, actual: BufferedImage, diffFile: File): CompareResult {
    if (baseline.width != actual.width || baseline.height != actual.height) {
        return CompareResult(
            changedPixels = 0,
            totalPixels = 0,
            changedRatio = 1.0,
            meanDiff = 255.0,
            maxBlockRatio = 1.0,
            worstBlock = "-",
            passed = false,
            failure = "尺寸不一致：基线 ${baseline.width}×${baseline.height}，当前 ${actual.width}×${actual.height}",
        )
    }
    val width = baseline.width
    val height = baseline.height
    val total = width * height
    val blocksX = ceil(width.toDouble() / BLOCK).toInt()
    val blocksY = ceil(height.toDouble() / BLOCK).toInt()
    val blockChanged = IntArray(blocksX * blocksY)
    val blockPixels = IntArray(blocksX * blocksY)
    val diff = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    var changed = 0
    var sum = 0L
    var maxBlockRatio = 0.0
    var worstBlock = "-"
    for (y in 0 until height) {
        val blockY = y / BLOCK
        for (x in 0 until width) {
            val a = baseline.getRGB(x, y)
            val b = actual.getRGB(x, y)
            val delta = maxChannelDelta(a, b)
            sum += delta.toLong()
            val block = blockY * blocksX + x / BLOCK
            blockPixels[block]++
            val isChanged = delta > PIXEL_DELTA
            if (isChanged) {
                changed++
                blockChanged[block]++
            }
            val out = if (isChanged) {
                0xFFFF0000.toInt()
            } else {
                val gray = luminance(a)
                if (gray >= 250) 0xFFFFFFFF.toInt() else 0xFFBFBFBF.toInt()
            }
            diff.setRGB(x, y, out)
        }
    }
    for (i in blockPixels.indices) {
        if (blockPixels[i] == 0) continue
        val ratio = blockChanged[i].toDouble() / blockPixels[i]
        if (ratio > maxBlockRatio) {
            maxBlockRatio = ratio
            val bx = i % blocksX
            val by = i / blocksX
            worstBlock = "x=${bx * BLOCK}..${minOf(width - 1, bx * BLOCK + BLOCK - 1)}," +
                "y=${by * BLOCK}..${minOf(height - 1, by * BLOCK + BLOCK - 1)}"
        }
    }
    if (changed > 0 || maxBlockRatio > 0.0) {
        ImageIO.write(diff, "png", diffFile)
    }
    val changedRatio = changed.toDouble() / total
    val meanDiff = sum.toDouble() / total
    val failure = when {
        changedRatio > MAX_CHANGED_RATIO ->
            "全图差异率 ${"%.4f".format(changedRatio * 100)}% > ${"%.4f".format(MAX_CHANGED_RATIO * 100)}%"
        meanDiff > MAX_MEAN_DIFF -> "平均差 ${"%.4f".format(meanDiff)} > $MAX_MEAN_DIFF"
        maxBlockRatio > MAX_BLOCK_RATIO ->
            "分块最大差异 ${"%.1f".format(maxBlockRatio * 100)}% > ${"%.0f".format(MAX_BLOCK_RATIO * 100)}%（${worstBlock}）"
        else -> null
    }
    return CompareResult(
        changedPixels = changed,
        totalPixels = total,
        changedRatio = changedRatio,
        meanDiff = meanDiff,
        maxBlockRatio = maxBlockRatio,
        worstBlock = worstBlock,
        passed = failure == null,
        failure = failure,
    )
}

private fun maxChannelDelta(a: Int, b: Int): Int {
    val dr = abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
    val dg = abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
    val db = abs((a and 0xFF) - (b and 0xFF))
    return max(dr, max(dg, db))
}

private fun luminance(rgb: Int): Int {
    val r = (rgb shr 16) and 0xFF
    val g = (rgb shr 8) and 0xFF
    val b = rgb and 0xFF
    return (r * 299 + g * 587 + b * 114) / 1000
}
