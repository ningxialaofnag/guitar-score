package com.guitarscore.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.Orientation
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.Transform
import com.guitarscore.contract.Viewport
import com.guitarscore.core.layout.LayoutRules
import com.guitarscore.core.layout.ScoreLayoutEngine
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.semantic.ScoreSemantics
import com.guitarscore.ui.PerformanceScoreView
import com.guitarscore.ui.ScorePageView
import com.guitarscore.ui.performance.AutoAdvanceRules
import com.guitarscore.ui.performance.ManualPerformanceClock
import com.guitarscore.ui.performance.PerformanceRunState
import com.guitarscore.ui.performance.PerformanceSession
import com.guitarscore.ui.performance.PerformanceViewPainter
import com.guitarscore.ui.performance.PerformanceViewRules
import com.guitarscore.ui.performance.PerformanceViewport
import com.guitarscore.ui.performance.RowTiming
import com.guitarscore.ui.performance.ScoreTempoRowTiming
import com.guitarscore.ui.render.RenderRules
import com.guitarscore.ui.render.ScoreRenderer
import com.guitarscore.ui.render.SkiaRenderTarget
import com.guitarscore.ui.render.SkiaMusicFont
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.math.roundToInt
import kotlin.system.exitProcess

/**
 * 渲染层预览／实测程序：跑真实乐谱的完整链路，出 PNG，跑一帧耗时，然后把页面开在窗口里。
 *
 * 为什么需要它：契约测试只能证明「x 来自 event_x」，证明不了「这张谱能不能看」。
 * 验收要看图，性能要真实数据，所以这两件事放在一个可执行程序里，一条命令全部产出。
 */
fun main(args: Array<String>) {
    val options = Options.parse(args)
    val rootDir = File(System.getProperty("guitarscore.root") ?: System.getProperty("user.dir"))
    val scoreFile = File(options.score ?: File(rootDir, Options.DEFAULT_SCORE).path)
    if (!scoreFile.isFile) {
        System.err.println("找不到乐谱：${scoreFile.path}")
        exitProcess(2)
    }
    val outDir = File(options.out ?: File(rootDir, "docs/handoff/assets").path).also { it.mkdirs() }

    // ── 1. MusicXML → Score ────────────────────────────────────────────────
    val parseStart = System.nanoTime()
    val score = MusicXmlScoreParser().parse(scoreFile.readBytes(), ScoreFormat.MUSICXML)
    val parseMs = (System.nanoTime() - parseStart) / 1e6

    // ── 2. Score → LinearTimeline（演奏顺序展开） ────────────────────────────
    val expandStart = System.nanoTime()
    val timeline = ScoreSemantics.expand(score)
    val expandMs = (System.nanoTime() - expandStart) / 1e6

    // ── 3. 排版（指法未就绪：契约要求「谱面先出来」）───────────────────────
    val viewport = Viewport(
        width_px = options.pageWidth,
        height_px = options.pageHeight,
        orientation = Orientation.PORTRAIT,
        scale = 1.0,
    )
    val rules = when {
        options.performance -> LayoutRules.PERFORMANCE
        options.reading -> LayoutRules.READING
        else -> LayoutRules.PAGE
    }
    val layoutStart = System.nanoTime()
    val layout = ScoreLayoutEngine(rules).build(
        score = score,
        timeline = timeline,
        fingering = DemoFingering.build(timeline),
        vp = viewport,
        mode = if (options.performance) LayoutMode.PERFORMANCE else LayoutMode.PAGE,
    )
    val layoutMs = (System.nanoTime() - layoutStart) / 1e6

    // ── 3b. 指法编辑界面（T-0305）：真求解 + 剧本 + 面板出图，不走普通渲染 ──────
    if (options.edit) {
        runEditMode(
            layout = layout,
            timeline = timeline,
            scoreName = scoreFile.name,
            outDir = outDir,
            showWindow = options.showWindow,
        )
        return
    }

    // ── 4. 渲染 ───────────────────────────────────────────────────────────
    val font = SkiaMusicFont.loadBundled()

    // 演奏模式（按行放大）：不是「再画一张整页」，而是取当前行 ±N + 行高亮 + 自动推进。
    // 与普通预览分开走，避免 --performance 出图的行为被悄悄改掉。
    if (options.performanceView) {
        val rowTimings = ScoreTempoRowTiming(score).rows(layout)
        renderPerformanceMode(
            scoreFile = scoreFile,
            layout = layout,
            rowTimings = rowTimings,
            rules = rules,
            scale = options.scale,
            outDir = outDir,
            font = font,
            initialRow = options.performanceRow,
            parseMs = parseMs,
            expandMs = expandMs,
            layoutMs = layoutMs,
            timelineEvents = timeline.events.size,
            noteCount = score.measures.sumOf { m -> m.voices.sumOf { it.events.size } },
            measures = score.measures.size,
        )
        if (options.showWindow && layout.system_count > 0) {
            val session = PerformanceSession(
                row_timings = rowTimings,
                auto_advance = AutoAdvanceRules(),
                initial_row = options.performanceRow.coerceIn(0, layout.system_count - 1),
            )
            openPerformanceWindow(layout, session, scoreFile.name)
        }
        return
    }

    val renderer = ScoreRenderer(RenderRules.PRINT, font)
    val pages = layout.pages.size.coerceAtMost(options.maxPages)
    val scale = options.scale
    val drawnStats = LinkedHashMap<String, Int>()

    val pageTimes = ArrayList<Double>()
    for (pageIndex in 0 until pages) {
        val systems = layout.pages[pageIndex].systems
        // 预热 3 次，再计时 N 次取中位数（与 spike 同口径：只计 draw，不含 PNG 编码）
        repeat(3) { renderSystems(layout, systems, scale, renderer, font, encode = false) }
        val samples = (0 until options.benchIterations).map {
            renderSystems(layout, systems, scale, renderer, font, encode = false).drawMs
        }
        pageTimes.add(samples.sorted()[samples.size / 2])

        val outcome = renderSystems(layout, systems, scale, renderer, font, encode = true)
        outcome.stats.drawn_by_kind.forEach { (kind, count) -> drawnStats[kind] = (drawnStats[kind] ?: 0) + count }
        val pngFile = File(outDir, options.filePrefix(pageIndex))
        pngFile.writeBytes(outcome.png ?: ByteArray(0))
        println(
            "  第 ${pageIndex + 1} 页：${"%.2f".format(java.util.Locale.US, outcome.drawMs)} ms，" +
                "${systems.size} 行，${outcome.stats.glyph_total} 个字形 → ${pngFile.path}",
        )
    }

    // 单行耗时（契约：单行 ≤4 ms）
    val firstPage = layout.pages.firstOrNull()
    val rowTimes = firstPage?.systems?.map { system ->
        repeat(3) { renderSystems(layout, listOf(system), scale, renderer, font, encode = false) }
        val samples = (0 until options.benchIterations).map {
            renderSystems(layout, listOf(system), scale, renderer, font, encode = false).drawMs
        }
        samples.sorted()[samples.size / 2]
    } ?: emptyList()

    printReport(
        scoreFile = scoreFile,
        parseMs = parseMs,
        expandMs = expandMs,
        layoutMs = layoutMs,
        layout = layout,
        pages = pages,
        pageTimes = pageTimes,
        rowTimes = rowTimes,
        glyphStats = drawnStats,
        font = font,
        outDir = outDir,
        rules = rules,
        scale = scale,
        timelineEvents = timeline.events.size,
        noteCount = score.measures.sumOf { m -> m.voices.sumOf { it.events.size } },
        measures = score.measures.size,
    )

    printFontMetrics(font)
    if (options.fontProbe) probeFont(font)
    if (options.debugGlyphs > 0) dumpGlyphs(layout, options.debugGlyphs)

    if (options.showWindow) {
        openWindow(layout, scoreFile.name)
    }
}

// ── 绘制 ────────────────────────────────────────────────────────────────

/** 一次离屏绘制的结果。`png` 为 null 表示这次只测时间、不做 PNG 编码。 */
private class RenderOutcome(
    val png: ByteArray?,
    val drawMs: Double,
    val stats: com.guitarscore.ui.render.RenderStats,
)

/**
 * 离屏画一组 system。
 *
 * 绘制路径与窗口内完全一致：[ScoreRenderer] → [RenderTarget] → 同一个
 * [SkiaMusicFont] / [RenderRules]。区别只在图元落点：这里的后端是 skia 栅格 Canvas，
 * 窗口里是 Compose `DrawScope`（两者在 skiko 上都归结为同一组 skia 调用）。
 *
 * @param encode false 时跳过 PNG 编码，只测 draw 耗时（性能口径：不含编码）。
 */
private fun renderSystems(
    layout: LayoutResult,
    systems: List<com.guitarscore.contract.SystemLayout>,
    scale: Double,
    renderer: ScoreRenderer,
    font: SkiaMusicFont,
    encode: Boolean,
): RenderOutcome {
    val vp = layout.viewport
    val width = (vp.width_px * scale).roundToInt()
    val height = (vp.height_px * scale).roundToInt()
    val (surface, canvas) = SkiaRenderTarget.rasterSurface(width, height)
    val target = SkiaRenderTarget(canvas, font)
    val xform = Transform(scale_x = scale, scale_y = scale, translate_x = 0.0, translate_y = 0.0)

    var stats = com.guitarscore.ui.render.RenderStats.EMPTY
    val started = System.nanoTime()
    renderer.withTarget(target) {
        for (system in systems) renderer.draw(system, xform)
    }
    val drawMs = (System.nanoTime() - started) / 1e6
    stats = renderer.last_stats

    val png = if (encode) {
        surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes ?: ByteArray(0)
    } else {
        null
    }
    return RenderOutcome(png, drawMs, stats)
}

// ── 报告 ────────────────────────────────────────────────────────────────

private fun printReport(
    scoreFile: File,
    parseMs: Double,
    expandMs: Double,
    layoutMs: Double,
    layout: LayoutResult,
    pages: Int,
    pageTimes: List<Double>,
    rowTimes: List<Double>,
    glyphStats: Map<String, Int>,
    font: SkiaMusicFont,
    outDir: File,
    rules: LayoutRules,
    scale: Double,
    timelineEvents: Int,
    noteCount: Int,
    measures: Int,
) {
    fun ms(value: Double) = "%.2f".format(java.util.Locale.US, value)
    val totalGlyphs = glyphStats.values.sum()
    println()
    println("═══ 渲染层实测（${scoreFile.name}）═══")
    println("谱面：$measures 小节 / $noteCount 谱面事件 / $timelineEvents 线性事件 / ${layout.system_count} 行 / ${layout.pages.size} 页")
    println("线距：${rules.staff_space_mm} mm，页面 ${layout.viewport.width_px.toInt()}×${layout.viewport.height_px.toInt()} 逻辑 px，出图 ${(scale)}×")
    println("字体：music=${font.musicFamily} / text=${font.textFamily}")
    println("链路：解析 ${ms(parseMs)} ms → 展开 ${ms(expandMs)} ms → 排版 ${ms(layoutMs)} ms")
    println()
    println("一帧绘制（仅 draw，不含 PNG 编码）：")
    pageTimes.forEachIndexed { index, t -> println("  第 ${index + 1} 页：$t ms".replace("$t", ms(t))) }
    if (pageTimes.isNotEmpty()) {
        println("  整页中位数：${ms(pageTimes.sorted()[pageTimes.size / 2])} ms（spike 基线 7.04 ms / 480 音符 / 1440 字形）")
    }
    if (rowTimes.isNotEmpty()) {
        println("  单行中位数：${ms(rowTimes.sorted()[rowTimes.size / 2])} ms（契约预算 4 ms/行）")
    }
    println("  字形总数（前 $pages 页）：$totalGlyphs  ${glyphStats.entries.sortedBy { it.key }.joinToString { "${it.key}=${it.value}" }}")
    println("产物目录：${outDir.path}")
}


// ── 字体度量（报告要用它决定「字号给多大才看得清」）─────────────────────

/**
 * 实测 SMuFL 两类符号的墨迹/em 比例。
 *
 * 这是本卡要落地的两个 spike 坑之一：谱表级符号（谱号/符头/休止符）按
 * 1 em = 4 staff space 画；文字级符号（fingering 圈号）的墨迹远小于 1 em，
 * 必须单独给字号，否则圈号会小到看不清。数字说话，不靠感觉。
 */
private fun printFontMetrics(font: SkiaMusicFont) {
    val space = 7.8 // LayoutRules.PAGE 的 space_px：1.50 mm × 5.20 px/mm
    val staffEm = 4.0 * space
    val textEm = 1.30 * space
    fun ink(text: String, em: Double, face: com.guitarscore.ui.render.FontFace): String {
        val b = font.inkBounds(text, em, face)
        return "ink ${"%.2f".format(java.util.Locale.US, b.width)}×${"%.2f".format(java.util.Locale.US, b.height)}" +
            " (${"%.2f".format(java.util.Locale.US, b.height / em)} em) adv " +
            "%.2f".format(java.util.Locale.US, font.advance(text, em, face))
    }
    println()
    println("字体度量（space=7.8 逻辑 px；谱表级 em=${"%.2f".format(java.util.Locale.US, staffEm)}，文字级 em=${"%.2f".format(java.util.Locale.US, textEm)}）：")
    println("  G clef      : " + ink(com.guitarscore.ui.render.Smufl.G_CLEF, staffEm, com.guitarscore.ui.render.FontFace.MUSIC))
    println("  notehead    : " + ink(com.guitarscore.ui.render.Smufl.NOTEHEAD_BLACK, staffEm, com.guitarscore.ui.render.FontFace.MUSIC))
    println("  quarter rest: " + ink(com.guitarscore.ui.render.Smufl.REST_QUARTER, staffEm, com.guitarscore.ui.render.FontFace.MUSIC))
    println("  fingering 1 : " + ink(com.guitarscore.ui.render.Smufl.fingering(1)!!, textEm, com.guitarscore.ui.render.FontFace.MUSIC))
    println("  fingering 3 : " + ink(com.guitarscore.ui.render.Smufl.fingering(3)!!, textEm, com.guitarscore.ui.render.FontFace.MUSIC))
    println("  digit 5     : " + ink("5", textEm, com.guitarscore.ui.render.FontFace.TEXT) +
        " cap ${"%.2f".format(java.util.Locale.US, font.capHeight(textEm, com.guitarscore.ui.render.FontFace.TEXT))}")
    println("  pima letter : " + ink("i", textEm, com.guitarscore.ui.render.FontFace.TEXT))
}


/**
 * 字体探针：把单个字形画到白底上，**扫描像素**求真实墨迹盒，再和 `inkBounds()` 对比。
 *
 * 为什么要这么做：字体度量有两个容易混的口径——布局盒（含 ascent/descent 留白）与
 * 轮廓紧包围盒。渲染层居中用的是后者；不一致会让符头/圈号系统性偏移，而这类偏移在
 * 单张谱上几乎看不出来。这里用像素做裁判，数字进报告。
 */
private fun probeFont(font: SkiaMusicFont) {
    val em = 100.0
    val samples = listOf(
        Triple("G clef", com.guitarscore.ui.render.Smufl.G_CLEF, com.guitarscore.ui.render.FontFace.MUSIC),
        Triple("notehead", com.guitarscore.ui.render.Smufl.NOTEHEAD_BLACK, com.guitarscore.ui.render.FontFace.MUSIC),
        Triple("rest", com.guitarscore.ui.render.Smufl.REST_QUARTER, com.guitarscore.ui.render.FontFace.MUSIC),
        Triple("fingering 1", com.guitarscore.ui.render.Smufl.fingering(1)!!, com.guitarscore.ui.render.FontFace.MUSIC),
        Triple("digit 5", "5", com.guitarscore.ui.render.FontFace.TEXT),
        Triple("pima i", "i", com.guitarscore.ui.render.FontFace.TEXT),
    )
    val width = 300
    val height = 400
    val baseline = 250.0
    println()
    println("字体探针（em=100 px，基线 y=250；单位：px / em 比例）：")
    println("  ${"字形".padEnd(11)} ${"像素墨迹".padEnd(16)} ${"inkBounds".padEnd(16)} 基线以上 基线以下")
    writeGlyphProbeStrip(font, em)
    for ((label, text, face) in samples) {
        val (surface, canvas) = com.guitarscore.ui.render.SkiaRenderTarget.rasterSurface(width, height)
        val target = com.guitarscore.ui.render.SkiaRenderTarget(canvas, font)
        target.text(text, 20.0, baseline, em, face, 0xFF000000.toInt())
        val image = surface.makeImageSnapshot()
        val bitmap = org.jetbrains.skia.Bitmap.makeFromImage(image)
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (bitmap.getColor(x, y) != 0xFFFFFFFF.toInt()) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        val ink = font.inkBounds(text, em, face)
        fun f(v: Double) = "%.2f".format(java.util.Locale.US, v)
        val pxW = (maxX - minX + 1).toDouble()
        val pxH = (maxY - minY + 1).toDouble()
        println(
            "  ${label.padEnd(11)} ${(f(pxW) + "×" + f(pxH)).padEnd(16)}" +
                " ${(f(ink.width) + "×" + f(ink.height)).padEnd(16)}" +
                " ${f(baseline - minY)} ${f(maxY - baseline)}",
        )
    }
}


/** 把探针字形并排画成一张图，供人眼看形状（同时作为交接物）。 */
private fun writeGlyphProbeStrip(font: SkiaMusicFont, em: Double) {
    val samples = listOf(
        com.guitarscore.ui.render.Smufl.G_CLEF to com.guitarscore.ui.render.FontFace.MUSIC,
        com.guitarscore.ui.render.Smufl.NOTEHEAD_BLACK to com.guitarscore.ui.render.FontFace.MUSIC,
        com.guitarscore.ui.render.Smufl.REST_QUARTER to com.guitarscore.ui.render.FontFace.MUSIC,
        com.guitarscore.ui.render.Smufl.fingering(1)!! to com.guitarscore.ui.render.FontFace.MUSIC,
        com.guitarscore.ui.render.Smufl.fingering(3)!! to com.guitarscore.ui.render.FontFace.MUSIC,
        "5" to com.guitarscore.ui.render.FontFace.TEXT,
        "i" to com.guitarscore.ui.render.FontFace.TEXT,
    )
    val cell = 150
    val width = cell * samples.size
    val height = 260
    val (surface, canvas) = com.guitarscore.ui.render.SkiaRenderTarget.rasterSurface(width, height)
    val target = com.guitarscore.ui.render.SkiaRenderTarget(canvas, font)
    samples.forEachIndexed { index, (text, face) ->
        val ink = font.inkBounds(text, em, face)
        val centerX = index * cell + cell / 2.0
        target.text(text, centerX - ink.centerX, 180.0, em, face, 0xFF141414.toInt())
    }
    val outDir = System.getProperty("guitarscore.out")?.let { File(it) }
        ?: File(System.getProperty("guitarscore.root") ?: ".", "docs/handoff/assets")
    outDir.mkdirs()
    File(outDir, "glyph-probe.png").writeBytes(
        surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes ?: ByteArray(0),
    )
    println("  探针字形图：${File(outDir, "glyph-probe.png").path}（G clef / 符头 / 休止符 / 圈号1 / 圈号3 / 数字5 / pima i）")
}


/** 打印前 N 个字形的几何，用于核对「渲染层读到的是排版层给的坐标」。 */
private fun dumpGlyphs(layout: LayoutResult, count: Int) {
    val system = layout.pages.firstOrNull()?.systems?.firstOrNull() ?: return
    println()
    println("前 $count 个字形（system 0，逻辑 px；y_top=${system.y_top} y_bottom=${system.y_bottom}）：")
    system.glyphs.take(count).forEach { glyph ->
        println(
            "  ${glyph.kind.padEnd(12)} x=${"%.2f".format(java.util.Locale.US, glyph.x)}" +
                " y=${"%.2f".format(java.util.Locale.US, glyph.y)}" +
                " w=${"%.2f".format(java.util.Locale.US, glyph.width)}" +
                " h=${"%.2f".format(java.util.Locale.US, glyph.height)}" +
                " text=${glyph.text ?: "-"} li=${glyph.event_linear_index ?: "-"}",
        )
    }
    println("  event_x[0..5] = " + system.event_x.take(6).joinToString { "%.2f".format(java.util.Locale.US, it) })
}

// ── 窗口 ────────────────────────────────────────────────────────────────

private fun openWindow(layout: LayoutResult, title: String) {
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "A3 渲染层预览 — $title",
            state = rememberWindowState(size = DpSize(1032.dp, 1376.dp)),
        ) {
            val vp = remember { layout.viewport }
            Column(
                modifier = Modifier.fillMaxSize()
                    .background(Color(0xFFE8E8EE))
                    .verticalScroll(rememberScrollState()),
            ) {
                BasicText(
                    text = "共 ${layout.pages.size} 页 · ${layout.system_count} 行 · " +
                        "线距 ${vp.width_px.toInt()}×${vp.height_px.toInt()} 逻辑 px",
                    modifier = Modifier.padding(8.dp),
                )
                for (index in layout.pages.indices) {
                    ScorePageView(
                        layout = layout,
                        pageIndex = index,
                        modifier = Modifier.fillMaxWidth()
                            .padding(8.dp)
                            .aspectRatio((vp.width_px / vp.height_px).toFloat()),
                    )
                }
            }
        }
    }
}

// ── 演奏模式（按行放大）─────────────────────────────────────────────────

/**
 * 出一张演奏模式图，并把「自动推进会怎么走」打印出来。
 *
 * 自动推进不是靠真实音源驱动的：它读 `Score.tempo_map` 算出每行的秒数，
 * 再用注入的 [ManualPerformanceClock] 把整首曲子跑一遍。这样「行末前 2 秒切行」
 * 是**可复现的数字**，不是「看起来会动」。
 */
private fun renderPerformanceMode(
    scoreFile: File,
    layout: LayoutResult,
    rowTimings: List<RowTiming>,
    rules: LayoutRules,
    scale: Double,
    outDir: File,
    font: SkiaMusicFont,
    initialRow: Int,
    parseMs: Double,
    expandMs: Double,
    layoutMs: Double,
    timelineEvents: Int,
    noteCount: Int,
    measures: Int,
) {
    fun f(value: Double, digits: Int = 2) = "%.${digits}f".format(java.util.Locale.US, value)
    println()
    println("═══ 演奏模式（按行放大）═══")
    println("谱面：$measures 小节 / $noteCount 谱面事件 / $timelineEvents 线性事件 / ${layout.system_count} 行")
    println("链路：解析 ${f(parseMs)} ms → 展开 ${f(expandMs)} ms → 排版 ${f(layoutMs)} ms")
    if (layout.system_count == 0 || rowTimings.isEmpty()) {
        println("空谱：没有可显示的行，跳过出图。")
        return
    }

    val viewRules = PerformanceViewRules.DEFAULT
    val autoRules = AutoAdvanceRules()
    val measuredMm = PerformanceViewport.staffSpaceMm(layout, rules.px_per_mm)
    val rowPitch = PerformanceViewport.rowPitchPx(layout, viewRules, RenderRules.PRINT.fallback_space_px)
    val row = initialRow.coerceIn(0, layout.system_count - 1)

    println()
    println("线距实测：${if (measuredMm != null) f(measuredMm) else "?"} mm（规则 ${rules.staff_space_mm} mm，px/mm ${rules.px_per_mm}）")
    println("当前行：$row / ${layout.system_count - 1}；可见 ±${viewRules.neighbor_rows} 行；行距 ${f(rowPitch)} 逻辑 px")
    println("滚动：${viewRules.scroll_duration_millis} ms；提前量：${f(autoRules.lead_seconds)} s；淡出：${f(viewRules.dim_alpha_first_neighbor)}")
    println()
    println("行时间（按 Score.tempo_map 分段积分，提前量 ${f(autoRules.lead_seconds)} s）：")
    println("  行  system  小节      start(s)   end(s)    duration(s)  advance_at(s)")
    for (index in rowTimings.indices) {
        val timing = rowTimings[index]
        val span = layout.system(index).measure_span
        println(
            "  ${index.toString().padStart(2)}  ${index.toString().padStart(6)}  " +
                "${("${span.from}..${span.to}").padEnd(8)}  " +
                "${f(timing.start_seconds).padStart(8)}  ${f(timing.end_seconds).padStart(7)}  " +
                "${f(timing.duration_seconds).padStart(11)}  ${f(autoRules.advanceAtSeconds(timing)).padStart(12)}",
        )
    }

    // 自动推进模拟：注入 ManualPerformanceClock，10 ms 步进，把整首曲子跑一遍。
    println()
    println("自动推进模拟（注入时钟，10 ms 步进；不依赖真实音源）：")
    val simClock = ManualPerformanceClock(0L)
    val sim = PerformanceSession(rowTimings, autoRules, simClock, initial_row = 0)
    println("  t=0.000s 行 0（system 0）；下一行还有 ${sim.nextAutoAdvanceInMillis() ?: 0} ms")
    var previous = sim.current_row
    var elapsedMillis = 0L
    while (sim.run_state == PerformanceRunState.PLAYING && elapsedMillis < MAX_SIM_MILLIS) {
        simClock.advanceBy(10L)
        elapsedMillis += 10L
        sim.onFrame()
        if (sim.current_row != previous) {
            println(
                "  t=${f(elapsedMillis / 1000.0, 3)}s 行 ${sim.current_row}" +
                    "（system ${rowTimings[sim.current_row].system_index}），状态 ${sim.run_state}",
            )
            previous = sim.current_row
        }
    }

    // 出图：与窗口内同一条绘制路径（PerformanceViewPainter → Skia/Compose DrawScope）。
    val width = (layout.viewport.width_px * scale).roundToInt()
    val height = (layout.viewport.height_px * scale).roundToInt()
    val (surface, canvas) = SkiaRenderTarget.rasterSurface(width, height)
    val target = SkiaRenderTarget(canvas, font)
    val painter = PerformanceViewPainter(viewRules, RenderRules.PRINT, font)
    val xform = Transform(scale_x = scale, scale_y = scale, translate_x = 0.0, translate_y = 0.0)
    // 预热 3 次，再测 10 次取中位数（与整页渲染同口径：只计 paint，不含 PNG 编码）。
    repeat(3) {
        surface.canvas.clear(0xFFFFFFFF.toInt())
        painter.paint(layout, row.toFloat(), target, xform)
    }
    val samples = (0 until 10).map {
        surface.canvas.clear(0xFFFFFFFF.toInt())
        val started = System.nanoTime()
        painter.paint(layout, row.toFloat(), target, xform)
        (System.nanoTime() - started) / 1e6
    }
    surface.canvas.clear(0xFFFFFFFF.toInt())
    val stats = painter.paint(layout, row.toFloat(), target, xform)
    val drawMs = samples.sorted()[samples.size / 2]
    val pngFile = File(outDir, "render-performance-mode.png")
    pngFile.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes ?: ByteArray(0))
    println()
    println(
        "出图：${f(drawMs)} ms（10 次中位数，已预热），行 ${stats.drawn_system_indices}，${stats.glyph_total} 个字形，" +
            "高亮带 ${f(stats.focus_band_height_px)} px → ${pngFile.path}",
    )
    println("淡出：${stats.fade_alpha_by_system.entries.joinToString { "system ${it.key} α=${f(it.value)}" }}")
    println()
    println("对照基线：core-test/visual/baseline/10-performance.png 是「单个 system 在 PERFORMANCE 规则下」")
    println("的渲染基线。本视图没有改 SystemPainter / RenderRules / 字体，只在其上做取子集、平移、")
    println("高亮与淡出；视觉回归应保持 0 像素差异（见 bash _ci/visual-check.sh 的输出）。")
    println("谱面文件：${scoreFile.name}")
}

/** 自动推进模拟的上限：10 分钟。防止坏数据把模拟跑成死循环。 */
private const val MAX_SIM_MILLIS: Long = 600_000L

/** 演奏模式预览窗口：左右键/点击直接走会话的公开动作，便于人工验证暂停/继续。 */
private fun openPerformanceWindow(layout: LayoutResult, session: PerformanceSession, title: String) {
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "A3 演奏模式 — $title",
            state = rememberWindowState(size = DpSize(1032.dp, 1376.dp)),
        ) {
            Column(Modifier.fillMaxSize().background(Color(0xFFE8E8EE))) {
                Row(Modifier.fillMaxWidth().padding(8.dp)) {
                    BasicText(
                        text = "演奏模式 · 点击视图 = 前进一行并暂停自动 · 行 ${session.current_row + 1}/${session.row_count}",
                        modifier = Modifier.weight(1f),
                    )
                    BasicText(
                        text = "暂停/继续",
                        modifier = Modifier.padding(8.dp).clickable { session.togglePause() },
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = "下一行",
                        modifier = Modifier.padding(8.dp).clickable { session.onPedalPress() },
                    )
                }
                PerformanceScoreView(
                    layout = layout,
                    session = session,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
}

// ── 输入 ────────────────────────────────────────────────────────────────

private data class Options(
    val score: String? = null,
    val out: String? = null,
    val showWindow: Boolean = true,
    val performance: Boolean = false,
    /** 产品化 R6：整页阅读规则（每行最多 4 小节 + 行间均衡）。 */
    val reading: Boolean = false,
    /** 演奏模式视图（当前行 ±N + 高亮 + 自动推进）；隐含 [performance] = true。 */
    val performanceView: Boolean = false,
    /** 指法编辑界面（T-0305）：真求解一遍并在真实乐谱上跑「改指法→重算不覆盖」剧本。 */
    val edit: Boolean = false,
    /** 出图时把第几行放在视口中心；越界夹到首/末行。 */
    val performanceRow: Int = 1,
    val scale: Double = 2.0,
    val maxPages: Int = 3,
    val benchIterations: Int = 20,
    val fontProbe: Boolean = false,
    val debugGlyphs: Int = 0,
    val pageWidth: Double = 1032.0,
    val pageHeight: Double = 1376.0,
) {
    fun filePrefix(pageIndex: Int): String =
        if (performance) "render-performance-page-${pageIndex + 1}.png" else "render-page-${pageIndex + 1}.png"

    companion object {
        const val DEFAULT_SCORE = "core-test/golden/scores/sor-op60-no1-c-major.musicxml"

        fun parse(args: Array<String>): Options {
            var options = Options()
            var index = 0
            while (index < args.size) {
                when (val arg = args[index]) {
                    "--no-window" -> options = options.copy(showWindow = false)
                    "--performance" -> options = options.copy(performance = true)
                    "--reading" -> options = options.copy(reading = true)
                    "--performance-view" -> options = options.copy(performance = true, performanceView = true)
                    "--edit" -> options = options.copy(edit = true)
                    "--performance-row" -> options = options.copy(
                        performanceRow = args.getOrNull(++index)?.toIntOrNull() ?: options.performanceRow,
                    )
                    "--font-probe" -> options = options.copy(fontProbe = true)
                    "--debug-glyphs" -> options = options.copy(debugGlyphs = args.getOrNull(++index)?.toIntOrNull() ?: 20)
                    "--score" -> options = options.copy(score = args.getOrNull(++index))
                    "--out" -> options = options.copy(out = args.getOrNull(++index))
                    "--scale" -> options = options.copy(scale = args.getOrNull(++index)?.toDoubleOrNull() ?: options.scale)
                    "--pages" -> options = options.copy(maxPages = args.getOrNull(++index)?.toIntOrNull() ?: options.maxPages)
                    "--iterations" -> options = options.copy(
                        benchIterations = args.getOrNull(++index)?.toIntOrNull() ?: options.benchIterations,
                    )
                    "--page-width" -> options = options.copy(
                        pageWidth = args.getOrNull(++index)?.toDoubleOrNull() ?: options.pageWidth,
                    )
                    "--page-height" -> options = options.copy(
                        pageHeight = args.getOrNull(++index)?.toDoubleOrNull() ?: options.pageHeight,
                    )
                    else -> System.err.println("忽略未知参数：$arg")
                }
                index++
            }
            return options
        }
    }
}
