package com.guitarscore.core.recognition.preprocess

import com.guitarscore.core.recognition.PagePreprocessor
import com.guitarscore.core.recognition.PreprocessOutcome
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.PageQualityCheck
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.StageVersion
import com.guitarscore.core.recognition.contracts.Transform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * S1 纯 KMP 页面预处理（V21-102；V21-103 按真实页标定行带检测）。
 *
 * 输入是宿主解码后的 8-bit 灰度页；核心不读文件/不调模型/不改原图。
 * 流程：质量度量 → 投影估斜 → 小幅去斜（仅用于检测与裁图）→ 五线谱行检测 →
 * 六线谱（TAB）成组排除 → 上下 padding 裁图 → 确定性的无损 PNG + PageManifest。
 *
 * 坐标系：`bbox_in_page` 与 `Transform` 回投到**原始输入页像素**（旋转前）。
 * 去斜在内部只物化为裁图像素；`cropToPage` 的 rotationDeg=θ（p=C+R(θ)(q-C)）。
 * 阈值全部在 [PreprocessConfig] 中并带 preprocessVersion/paramsHash。
 */
class S1PagePreprocessor : PagePreprocessor {
    override suspend fun preprocessPage(raw: GrayPage, config: PreprocessConfig): PreprocessOutcome =
        preprocess(raw, config = config)

    /**
     * 宿主入口：可显式传原始文件字节与真实渲染 dpi。
     * 原文件字节只用于 file_hash；不修改、不重编码原文件。未传时以 canonical 灰度 PNG 的字节为来源哈希。
     */
    fun preprocess(
        raw: GrayPage,
        config: PreprocessConfig = PreprocessConfig(),
        originalBytes: ByteArray? = null,
        sourceDpi: Double? = null,
        pageIndex: Int = 0,
        pageLabel: String? = null,
    ): PreprocessOutcome {
        require(pageIndex in 0..999) { "pageIndex 必须在 0..999（pNNN）" }
        val pageId = "p" + pageIndex.toString().padStart(3, '0')
        val dpi = sourceDpi ?: config.targetRenderDpi
        require(dpi > 0 && dpi.isFinite()) { "dpi 必须为正有限数" }
        val sourceBytes = originalBytes ?: GrayPng.encode(raw)
        val source = SourceInfo(
            fileHash = Sha256.hex(sourceBytes),
            widthPx = raw.width,
            heightPx = raw.height,
            dpi = sourceDpi,
        )
        val stats = measure(raw)
        val checks = mutableListOf<PageQualityCheck>()
        val warnings = mutableListOf<String>()
        val stages = listOf(
            StageVersion(
                name = "s1-page-geometry",
                version = config.preprocessVersion,
                paramsHash = Sha256.hex(configDescriptor(config).encodeToByteArray()),
            ),
            StageVersion(
                name = "s1-png-encoder",
                version = "stored-deflate-png-1.0",
                paramsHash = Sha256.hex("gray8-filter0-stored-zlib".encodeToByteArray()),
            ),
        )

        fun result(
            status: String,
            systems: List<ManifestSystem> = emptyList(),
            crops: Map<String, GrayPage> = emptyMap(),
            pngs: Map<String, ByteArray> = emptyMap(),
            contextPngs: Map<String, ByteArray> = emptyMap(),
            fingerContextPngs: Map<String, ByteArray> = emptyMap(),
            expressionContextPngs: Map<String, ByteArray> = emptyMap(),
            noStaff: Boolean = false,
            currentChecks: List<PageQualityCheck> = checks.toList(),
            currentWarnings: List<String> = warnings.toList(),
        ): PreprocessOutcome = PreprocessOutcome(
            manifest = PageManifest(
                pageIndex = pageIndex,
                pageId = pageId,
                preprocessVersion = config.preprocessVersion,
                renderDpi = dpi,
                source = source,
                systems = systems,
                noStaff = noStaff,
                quality = PageQuality(status, currentChecks),
                warnings = currentWarnings,
                stageVersions = stages,
                schemaVersion = RecognitionSchemaVersions.PAGE_MANIFEST,
                originalPreserved = true,
            ),
            crops = crops,
            cropPngs = pngs,
            dynamicsContextPngs = contextPngs,
            fingerContextPngs = fingerContextPngs,
            expressionContextPngs = expressionContextPngs,
        )

        // 1) 硬门：分辨率。
        val resolutionOk = raw.width >= config.minPageWidthPx && raw.height >= config.minPageHeightPx
        checks += check(
            "resolution", resolutionOk, "${raw.width}x${raw.height}",
            ">=${config.minPageWidthPx}x${config.minPageHeightPx}",
            if (resolutionOk) null else "页面像素过低，无法按 600dpi 等价尺度切行。",
        )
        if (!resolutionOk) {
            warnings += "页面分辨率不足（${raw.width}x${raw.height}），已拒收，不进入 S2。"
            return result("reject")
        }

        // 2) 过暗。
        val exposureOk = stats.mean >= config.minMeanLuminance
        checks += check(
            "exposure", exposureOk, "mean=${fmt(stats.mean)}",
            "mean>=${fmt(config.minMeanLuminance)}",
            if (exposureOk) null else "页面过暗，无法可靠区分谱线和背景。",
        )
        if (!exposureOk) {
            warnings += "页面过暗（平均亮度 ${fmt(stats.mean)}），已拒收，不进入 S2。"
            return result("reject")
        }

        // 3) 空白 / 低对比（过曝）。空白页 no_staff=skipped，不当失败。
        if (stats.range <= config.blankContrastRange) {
            checks += check(
                "contrast", false, "range=${stats.range}", "range>=${config.minContrastRange}",
                "空白页，无任何可识别内容。",
            ).copy(status = "warn")
            checks += check(
                "sharpness", false, "lapVar=${fmt(stats.laplacianVariance)}",
                "lapVar>=${fmt(config.minSharpnessVariance)}", "空白页，无边缘可测。",
            ).copy(status = "warn")
            checks += PageQualityCheck(
                "staff_detection", "warn", "systems=0", "1..${config.maxSystemsPerPage}",
                "未检测到五线谱；空白 / 非谱页跳过，不算失败。",
            )
            warnings += "未检测到五线谱：空白页，跳过，不送入 S2。"
            return result("skipped", noStaff = true)
        }
        val contrastOk = stats.range >= config.minContrastRange
        checks += check(
            "contrast", contrastOk, "range=${stats.range}", "range>=${config.minContrastRange}",
            if (contrastOk) null else "对比不足或过曝，墨迹与纸面难以区分。",
        )
        if (!contrastOk) {
            warnings += "页面对比度不足或过曝（亮度范围 ${stats.range}），已拒收，不进入 S2。"
            return result("reject")
        }

        // 4) 模糊（不拿空白页当模糊拒收）。
        val sharpOk = stats.laplacianVariance >= config.minSharpnessVariance
        checks += check(
            "sharpness", sharpOk, "lapVar=${fmt(stats.laplacianVariance)}",
            "lapVar>=${fmt(config.minSharpnessVariance)}",
            if (sharpOk) null else "边缘能量过低，疑似模糊 / 重影；请重拍或重扫。",
        )
        if (!sharpOk) {
            warnings += "页面疑似模糊或重影（清晰度 ${fmt(stats.laplacianVariance)}），已拒收，不进入 S2。"
            return result("reject")
        }

        // 5) 投影估斜 + 行带检测。先检测再按 maxDeskew 拒收，避免把歪斜的谱误判成无谱。
        val estimated = estimateSkewDeg(raw, config)
        val foundRuns = classifyRuns(findLineBands(lineProfile(raw, estimated, config), raw.width, config), config)
        val initialCompactTab = compactTabRuns(raw, estimated, config)
        val detectedStaff = foundRuns.count {
            it.bands.size == 5 && !isCompactTabFiveLineRun(it.bands, initialCompactTab, config)
        }
        if (detectedStaff == 0) {
            checks += check(
                "staff_detection", false, "systems=0", "1..${config.maxSystemsPerPage}",
                "未检测到五线谱；无谱页跳过，不算失败。",
            ).copy(status = "warn")
            val tab = foundRuns.count { it.bands.size == 6 }
            if (tab > 0) warnings += "已跳过 $tab 个六线谱（TAB）区域，不送入 S2。"
            warnings += "未检测到五线谱；无谱页跳过，不送入 S2。"
            return result("skipped", noStaff = true)
        }

        val deskewOk = abs(estimated) <= config.maxDeskewDeg + 1e-9
        checks += check(
            "deskew", deskewOk, "angleDeg=${fmt(estimated)}", "abs(angleDeg)<=${fmt(config.maxDeskewDeg)}",
            if (deskewOk) null else "残余倾斜超过 S1 小幅去斜范围。",
        )
        if (!deskewOk) {
            warnings += "页面倾斜 ${fmt(estimated)}° 超过允许的 ±${fmt(config.maxDeskewDeg)}°，已拒收，不进入 S2。"
            return result("reject")
        }
        val countOk = detectedStaff <= config.maxSystemsPerPage
        checks += check(
            "staff_count", countOk, "systems=$detectedStaff", "1..${config.maxSystemsPerPage}",
            if (countOk) null else "检测到的系统数超过上限，可能是重复投影或异常页。",
        )
        if (!countOk) {
            warnings += "检测到 $detectedStaff 个系统，超过上限 ${config.maxSystemsPerPage}，已拒收，不进入 S2。"
            return result("reject")
        }

        // 小角度（<0.1°）不重采样；记录真实采用的角度。
        val angle = if (abs(estimated) < config.deskewSkipBelowDeg) 0.0 else estimated
        val bands = findLineBands(lineProfile(raw, angle, config), raw.width, config)
        val runs = classifyRuns(bands, config)
        val plainProfile = plainRowProfile(raw, angle, config.inkThreshold)
        val compactTab = tabLineRuns(
            plainProfile, raw.width, config,
            config.compactTabGuardLineSpacingMinPx,
            config.compactTabGuardLineSpacingMaxPx,
            config.compactTabGuardMinLines,
        )
        var compactTabSkipped = 0
        val staffs = mutableListOf<LineRun>()
        for (run in runs) {
            if (run.bands.size != 5) continue
            if (isCompactTabFiveLineRun(run.bands, compactTab, config)) {
                compactTabSkipped++
            } else {
                staffs += run
            }
        }
        val tabCount = runs.count { it.bands.size == 6 }
        // V21-103：真实吉他谱的 TAB 线距（约 46px@600dpi）大于五线谱线距上限，
        // 不会被 classifyRuns 当成六线谱。这里独立检测五线谱下方的等距长横线序列（TAB），
        // 作为裁图下沿的硬护栏，防止把 TAB 线、品位数字或符杠带进系统图。
        val tabTops = tabLineTops(plainProfile, raw.width, config)
        // RFC-2026-013：仅用于独立的力度上下文带（不参与、也不改变模型检测裁图）。
        // 2380px 排印页 TAB 顶线常被品位数字打断，用“只累计长度 >= 2 个五线谱线距的
        // 连续横线”的投影找紧凑 TAB 的几何护栏；带阈值沿用既有的 staffLineMinRunRatio。
        val guardSpacing = if (staffs.isEmpty()) 0.0 else staffs.sumOf {
            (it.bands.last().y - it.bands.first().y) / 4.0
        } / staffs.size
        val compactTabGuard = if (guardSpacing > 0.0) {
            tabLineRuns(
                lineProfile(raw, angle, config, minRun = max(4, ceil(guardSpacing * 2.0).toInt())),
                raw.width, config,
                config.compactTabGuardLineSpacingMinPx,
                config.compactTabGuardLineSpacingMaxPx,
                config.compactTabGuardMinLines,
                weakCoverage = config.staffLineMinRunRatio,
                strongCoverage = config.staffLineMinRunRatio,
            )
        } else {
            emptyList()
        }
        val compactTabTops = compactTabGuard.map { it.topRow }
        if (angle != 0.0) warnings += "已去斜 ${fmt(angle)}°（小角度重采样，仅作用于派生裁图，原图像素未改）。"
        if (tabCount > 0) warnings += "已跳过 $tabCount 个六线谱（TAB）区域，不送入 S2。"
        if (tabTops.isNotEmpty()) warnings += "已识别 ${tabTops.size} 个 TAB 区域并从系统图下沿排除。"
        if (compactTabSkipped > 0) {
            warnings += "已按紧凑 TAB 六线证据跳过 $compactTabSkipped 组被误识别为五线谱的 TAB 行。"
        }
        val systems = mutableListOf<ManifestSystem>()
        val crops = linkedMapOf<String, GrayPage>()
        val pngs = linkedMapOf<String, ByteArray>()
        val contextPngs = linkedMapOf<String, ByteArray>()
        val fingerContextPngs = linkedMapOf<String, ByteArray>()
        val expressionContextPngs = linkedMapOf<String, ByteArray>()
        for (run in staffs) {
            val ordinal = systems.size + 1
            val systemId = pageId + "-s" + ordinal.toString().padStart(2, '0')
            val first = run.bands.first()
            val last = run.bands.last()
            val spacing = (last.y - first.y) / 4.0
            if (spacing < config.minLineSpacingPx || spacing > config.maxLineSpacingPx) {
                warnings += "$systemId 的线距 ${fmt(spacing)}px 超出初始范围，已跳过该系统。"
                continue
            }
            val extent = staffExtent(raw, angle, run.bands, config.inkThreshold)
            val left = max(0, extent.first - config.horizontalPaddingPx)
            val right = minOf(raw.width, extent.second + 1 + config.horizontalPaddingPx)
            // 不只按谱线裁：向谱表上下做有界内容扩展，纳入音符、符干、加线，再留 padding。
            // 扩展遇到连续空白即停（容忍小于约 0.75 个线距的符头/加线间隙），防止把标题/歌词/相邻系统整块吃进来。
            val gapAllow = max(2, (spacing * 0.75).toInt())
            val maxExtension = max(config.systemPaddingPx * 4, (spacing * 8).toInt())
            var topInk = first.start
            var blank = 0
            var qy = first.start - 1
            var steps = 0
            while (qy >= 0 && blank <= gapAllow && steps < maxExtension) {
                if (rowHasInk(raw, angle, qy, extent.first, extent.second, config.inkThreshold)) {
                    topInk = qy
                    blank = 0
                } else {
                    blank++
                }
                qy--
                steps++
            }
            // V21-103：左下系统括线/纵线从五线谱一直连到 TAB，若把它算作“谱面内容”，
            // 向下扩展会贯穿到 TAB 线并把品位数字/扫弦箭头带进来。向下检查时跳过左侧
            // 约 1.3 个线距的括线带，只按五线谱本体的墨迹判断下沿。
            val bottomScanLeft = minOf(extent.second, extent.first + max(1, (spacing * 1.3).toInt() + 1))
            val top = max(0, topInk - config.systemPaddingPx)
            val tabTop = tabTops.firstOrNull { it > last.end }
            val bottom: Int
            if (tabTop != null) {
                // 以 TAB 顶线为锚，向上把与之相连的品位数字/扫弦箭头等标记载入“TAB 标注簇”；
                // 簇的第一行即裁图下沿上限。簇上方的五线谱本体内容（力度、踏板线、P.M. 等）
                // 一直到该上限都保留；两者之间只留正常 padding，不再靠“连续墨迹”判断，
                // 否则括线桥接会一路吃到 TAB，或长空白会误裁踏线/力度记号。
                val artifactTop = tabArtifactTop(
                    raw, angle, last.end, tabTop, bottomScanLeft, extent.second, config.inkThreshold, config,
                    spacing,
                )
                var lastContent = last.end - 1
                var ly = artifactTop - 1
                while (ly >= last.end) {
                    if (rowHasInk(raw, angle, ly, bottomScanLeft, extent.second, config.inkThreshold)) {
                        lastContent = ly
                        break
                    }
                    ly--
                }
                bottom = minOf(raw.height, artifactTop, lastContent + 1 + config.systemPaddingPx)
            } else {
                var bottomInk = last.end
                blank = 0
                qy = last.end
                steps = 0
                while (qy < raw.height && blank <= gapAllow && steps < maxExtension) {
                    if (rowHasInk(raw, angle, qy, bottomScanLeft, extent.second, config.inkThreshold)) {
                        bottomInk = qy + 1
                        blank = 0
                    } else {
                        blank++
                    }
                    qy++
                    steps++
                }
                bottom = minOf(raw.height, bottomInk + config.systemPaddingPx)
            }
            // RFC-2026-013：原裁图（bottom）保持不变，另外只把原裁图下方到
            // “TAB 标注簇首行之前、最后一个谱下墨迹行 + padding”的内容作为
            // 独立力度上下文带输出；它只供语义层做力度像素识别，不进入检测图。
            val guardTabTop = compactTabTops.firstOrNull { it > last.end }
            val contextBottom = if (guardTabTop == null) {
                bottom
            } else {
                val artifactTop = tabArtifactTop(
                    raw, angle, last.end, guardTabTop, bottomScanLeft, extent.second,
                    config.inkThreshold, config, spacing,
                )
                var lastContent = last.end - 1
                var ly = artifactTop - 1
                while (ly >= last.end) {
                    if (rowHasInk(raw, angle, ly, bottomScanLeft, extent.second, config.inkThreshold)) {
                        lastContent = ly
                        break
                    }
                    ly--
                }
                minOf(raw.height, artifactTop, lastContent + 1 + config.systemPaddingPx)
            }
            if (right <= left || bottom <= top) continue
            val cropW = right - left
            val cropH = bottom - top
            val crop = if (angle == 0.0) {
                raw.crop(left, top, right, bottom)
            } else {
                extractDeskewed(raw, angle, left, top, right, bottom)
            }
            val png = GrayPng.encode(crop)
            val cropRef = "derived/${config.preprocessVersion}/$pageId/$systemId.png"
            val transform = Transform(
                offsetX = 0.0, offsetY = 0.0, scaleX = 1.0, scaleY = 1.0, rotationDeg = angle,
            ).let { base ->
                val rad = angle * PI / 180.0
                val c = cos(rad)
                val s = sin(rad)
                val cx = raw.width / 2.0
                val cy = raw.height / 2.0
                val dx = left - cx
                val dy = top - cy
                base.copy(offsetX = cx + c * dx - s * dy, offsetY = cy + s * dx + c * dy)
            }
            val pageBox = PageGeometry.cropBoxToPage(
                transform, BBox(0.0, 0.0, cropW.toDouble(), cropH.toDouble()),
            )
            systems += ManifestSystem(
                systemId = systemId,
                order = ordinal,
                bboxInPage = pageBox,
                cropRef = cropRef,
                cropSha256 = Sha256.hex(png),
                cropSizePx = listOf(crop.width, crop.height),
                transform = transform,
                lineSpacingPx = spacing,
            )
            crops[systemId] = crop
            pngs[systemId] = png
            if (contextBottom > bottom) {
                val contextCrop = if (angle == 0.0) {
                    raw.crop(left, bottom, right, contextBottom)
                } else {
                    extractDeskewed(raw, angle, left, bottom, right, contextBottom)
                }
                contextPngs[systemId] = GrayPng.encode(contextCrop)
            }
            // 印刷右手指法通常位于系统裁图上沿之外的紧邻上方一行。旧 S1 的
            // 连续墨迹扩展会在该行与音符之间的空白止步，因此单独保留原裁图上方
            // 固定 5 个线距的像素带，只供语义层读取小写字形；不改变 crop/top。
            val fingerBandHeight = max(1, ceil(spacing * 5.0).toInt())
            val fingerBandTop = max(0, top - fingerBandHeight)
            if (fingerBandTop < top) {
                val fingerCrop = if (angle == 0.0) {
                    raw.crop(left, fingerBandTop, right, top)
                } else {
                    extractDeskewed(raw, angle, left, fingerBandTop, right, top)
                }
                fingerContextPngs[systemId] = GrayPng.encode(fingerCrop)
            }
            // RFC-2026-017: taller independent above-crop band for expression text OCR.
            // It never changes crop geometry, detector pixels or the finger-band bytes.
            val expressionBandHeight = max(1, ceil(spacing * 16.0).toInt())
            val expressionBandTop = max(0, top - expressionBandHeight)
            if (expressionBandTop < top) {
                val expressionCrop = if (angle == 0.0) {
                    raw.crop(left, expressionBandTop, right, top)
                } else {
                    extractDeskewed(raw, angle, left, expressionBandTop, right, top)
                }
                expressionContextPngs[systemId] = GrayPng.encode(expressionCrop)
            }
        }
        if (systems.isEmpty()) {
            warnings += "未找到满足线距约束的完整五线谱系统；无谱页跳过，不送入 S2。"
            return result(
                "skipped", noStaff = true, currentChecks = checks.toList(),
                currentWarnings = warnings.toList(),
            )
        }
        return result(
            "pass", systems = systems, crops = crops, pngs = pngs,
            contextPngs = contextPngs, fingerContextPngs = fingerContextPngs,
            expressionContextPngs = expressionContextPngs,
        )
    }

    private data class GrayStats(
        val mean: Double,
        val min: Int,
        val max: Int,
        val range: Int,
        val laplacianVariance: Double,
    )

    private data class LineBand(val y: Double, val start: Int, val end: Int)
    private data class LineRun(val bands: List<LineBand>)

    private fun measure(p: GrayPage): GrayStats {
        val hist = IntArray(256)
        var sum = 0L
        val pixels = p.pixels
        for (v in pixels) {
            val u = v.toInt() and 255
            hist[u]++
            sum += u
        }
        val n = pixels.size.toLong()
        var lo = 0
        while (lo < 255 && hist[lo] == 0) lo++
        var hi = 255
        while (hi > 0 && hist[hi] == 0) hi--
        val avg = sum.toDouble() / n.toDouble()
        var lapSum = 0.0
        var lapSq = 0.0
        var lapN = 0L
        val xStep = max(1, p.width / 800)
        for (y in 1 until p.height - 1) {
            var x = 1
            while (x < p.width - 1) {
                val c = p[x, y].toDouble()
                val lap = 4.0 * c - p[x - 1, y] - p[x + 1, y] - p[x, y - 1] - p[x, y + 1]
                lapSum += lap
                lapSq += lap * lap
                lapN++
                x += xStep
            }
        }
        val lapMean = if (lapN == 0L) 0.0 else lapSum / lapN
        val variance = if (lapN == 0L) 0.0 else max(0.0, lapSq / lapN - lapMean * lapMean)
        return GrayStats(avg, lo, hi, hi - lo, variance)
    }

    /**
     * 投影法估斜：把暗像素按 q=C+R(-θ)(p-C) 投到行方向；谱线水平时行直方图尖峰最强（sum c² 最大）。
     * 先粗后细，在 [-angleSearchMaxDeg,+angleSearchMaxDeg] 内搜索。返回的 θ 满足
     * p = C + R(θ)(q-C)，即 cropToPage 的 rotationDeg。
     */
    private fun estimateSkewDeg(p: GrayPage, config: PreprocessConfig): Double {
        val xStep = max(1, p.width / 480)
        val maxPoints = ((p.width + xStep - 1) / xStep).toLong() * p.height
        val xs = IntArray(maxPoints.toInt().coerceAtMost(Int.MAX_VALUE - 8))
        val ys = IntArray(xs.size)
        var count = 0
        var x = 0
        while (x < p.width) {
            for (y in 0 until p.height) {
                if (p[x, y] < config.inkThreshold) {
                    if (count == xs.size) break
                    xs[count] = x
                    ys[count] = y
                    count++
                }
            }
            x += xStep
        }
        if (count < 8) return 0.0
        val cx = (p.width - 1) / 2.0
        val cy = (p.height - 1) / 2.0
        val hist = IntArray(p.height + 8)
        fun score(deg: Double): Double {
            hist.fill(0)
            val rad = deg * PI / 180.0
            val c = cos(rad)
            val s = sin(rad)
            for (i in 0 until count) {
                val dx = xs[i] - cx
                val dy = ys[i] - cy
                val qy = (cy - dx * s + dy * c).roundToInt() + 4
                if (qy in hist.indices) hist[qy]++
            }
            var acc = 0L
            for (v in hist) acc += v.toLong() * v.toLong()
            return acc.toDouble()
        }
        val range = max(config.angleSearchMaxDeg, config.maxDeskewDeg * 2.0)
        var best = 0.0
        var bestScore = -1.0
        var a = -range
        while (a <= range + 1e-9) {
            val sc = score(a)
            if (sc > bestScore) { bestScore = sc; best = a }
            a += config.angleCoarseStepDeg
        }
        var step = config.angleFineStepDeg
        var center = best
        while (step >= config.angleFinalStepDeg - 1e-12) {
            var b = center - step * 4
            val end = center + step * 4
            var localBest = center
            var localScore = score(center)
            while (b <= end + 1e-9) {
                val sc = score(b)
                if (sc > localScore) { localScore = sc; localBest = b }
                b += step
            }
            center = localBest
            if (step == config.angleFinalStepDeg) break
            step = max(config.angleFinalStepDeg, step / 2.0)
        }
        return center
    }

    /**
     * V21-103：谱线行带投影。只累计同一行内长度 >= 页宽×staffLineMinRunRatio 的连续墨迹，
     * 把密集符头/符干/短符杠排除在谱线候选之外；否则真实拨弦谱中连续成片的短横杠会被误当成谱线。
     * 谱线本身的连续长度远大于门槛（真实 15 页约 97% 页宽；合成夹具 83% 页宽），不会被删掉。
     */
    private fun lineProfile(
        p: GrayPage, angleDeg: Double, config: PreprocessConfig,
        minRun: Int = max(1, (p.width * config.staffLineMinRunRatio).roundToInt()),
    ): IntArray {
        val inkThreshold = config.inkThreshold
        val out = IntArray(p.height)
        if (angleDeg == 0.0) {
            for (y in 0 until p.height) {
                var run = 0
                var kept = 0
                val base = y * p.width
                for (x in 0 until p.width) {
                    if ((p.pixels[base + x].toInt() and 255) < inkThreshold) {
                        run++
                    } else {
                        if (run >= minRun) kept += run
                        run = 0
                    }
                }
                if (run >= minRun) kept += run
                out[y] = kept
            }
            return out
        }
        val rad = angleDeg * PI / 180.0
        val c = cos(rad)
        val s = sin(rad)
        val cx = (p.width - 1) / 2.0
        val cy = (p.height - 1) / 2.0
        for (qy in 0 until p.height) {
            val dy = qy - cy
            var px = cx + c * (-cx) - s * dy
            var py = cy + s * (-cx) + c * dy
            var run = 0
            var kept = 0
            for (qx in 0 until p.width) {
                val ix = (px + 0.5).toInt()
                val iy = (py + 0.5).toInt()
                val ink = ix in 0 until p.width && iy in 0 until p.height &&
                    (p.pixels[iy * p.width + ix].toInt() and 255) < inkThreshold
                if (ink) {
                    run++
                } else {
                    if (run >= minRun) kept += run
                    run = 0
                }
                px += c
                py += s
            }
            if (run >= minRun) kept += run
            out[qy] = kept
        }
        return out
    }

    /**
     * V21-103：TAB 护栏用的原始行墨迹投影（所有暗像素都计数，不要求长连续段）。
     * 原因：TAB 线会被品位数字/符干打断，长连续段投影会漏掉顶部数条线；
     * 而整行墨迹覆盖仍能保留这些被打断的线。候选阈值 tabGuardTopWeakCoverage=0.35。
     */
    private fun plainRowProfile(p: GrayPage, angleDeg: Double, inkThreshold: Int): IntArray {
        val out = IntArray(p.height)
        if (angleDeg == 0.0) {
            for (y in 0 until p.height) {
                var count = 0
                val base = y * p.width
                for (x in 0 until p.width) {
                    if ((p.pixels[base + x].toInt() and 255) < inkThreshold) count++
                }
                out[y] = count
            }
            return out
        }
        val rad = angleDeg * PI / 180.0
        val c = cos(rad)
        val s = sin(rad)
        val cx = (p.width - 1) / 2.0
        val cy = (p.height - 1) / 2.0
        for (qy in 0 until p.height) {
            val dy = qy - cy
            var px = cx + c * (-cx) - s * dy
            var py = cy + s * (-cx) + c * dy
            var count = 0
            for (qx in 0 until p.width) {
                val ix = (px + 0.5).toInt()
                val iy = (py + 0.5).toInt()
                if (ix in 0 until p.width && iy in 0 until p.height &&
                    (p.pixels[iy * p.width + ix].toInt() and 255) < inkThreshold
                ) count++
                px += c
                py += s
            }
            out[qy] = count
        }
        return out
    }

    /**
     * V21-103：从整页的行墨迹投影里找 TAB 六线谱候选：至少 tabGuardMinLines 条等距长横线，
     * 线距 38–60px（600dpi），相邻线距相对首距偏差 <= tabGuardSpacingToleranceRatio。
     * 返回每个候选中首条线的起始行；裁图下沿由其上方的 TAB 标注簇首行决定（见 tabArtifactTop）。
     * 仅按几何等距长横线判断；15 页真实样本上每个系统恰好对应一个候选。
     */
    private data class TabGuardRun(val topRow: Int, val lineCenters: List<Double>)

    private fun tabLineTops(profile: IntArray, width: Int, config: PreprocessConfig): List<Int> =
        tabLineRuns(
            profile, width, config,
            config.tabGuardLineSpacingMinPx,
            config.tabGuardLineSpacingMaxPx,
            config.tabGuardMinLines,
        ).map { it.topRow }

    private fun tabLineRuns(
        profile: IntArray, width: Int, config: PreprocessConfig,
        minSpacingPx: Double, maxSpacingPx: Double, minLines: Int,
        weakCoverage: Double = config.tabGuardTopWeakCoverage,
        strongCoverage: Double = config.tabGuardRowInkCoverage,
    ): List<TabGuardRun> {
        val weak = max(6, ceil(width * weakCoverage).toInt())
        val strong = max(6, ceil(width * strongCoverage).toInt())
        data class RowBand(val y: Double, val start: Int, val end: Int, val peak: Int)
        val bands = mutableListOf<RowBand>()
        var y = 0
        while (y < profile.size) {
            if (profile[y] < weak) { y++; continue }
            val start = y
            var weight = 0L
            var weighted = 0L
            var peak = 0
            while (y < profile.size && profile[y] >= weak) {
                weight += profile[y].toLong()
                weighted += profile[y].toLong() * y.toLong()
                if (profile[y] > peak) peak = profile[y]
                y++
            }
            bands += RowBand(weighted.toDouble() / weight.toDouble(), start, y, peak)
        }
        val out = mutableListOf<TabGuardRun>()
        var i = 0
        while (i < bands.size - 1) {
            val firstGap = bands[i + 1].y - bands[i].y
            if (firstGap < minSpacingPx || firstGap > maxSpacingPx) {
                i++
                continue
            }
            var j = i + 2
            while (j < bands.size) {
                val gap = bands[j].y - bands[j - 1].y
                if (gap < minSpacingPx || gap > maxSpacingPx) break
                if (abs(gap - firstGap) > config.tabGuardSpacingToleranceRatio * firstGap) break
                j++
            }
            val run = bands.subList(i, j)
            val strongCount = run.count { it.peak >= strong }
            if (run.size >= minLines && strongCount >= minOf(minLines - 1, run.size)) {
                out += TabGuardRun(run.first().start, run.map { it.y })
                i = j
            } else {
                i++
            }
        }
        return out
    }

    private fun compactTabRuns(p: GrayPage, angleDeg: Double, config: PreprocessConfig): List<TabGuardRun> =
        tabLineRuns(
            plainRowProfile(p, angleDeg, config.inkThreshold), p.width, config,
            config.compactTabGuardLineSpacingMinPx,
            config.compactTabGuardLineSpacingMaxPx,
            config.compactTabGuardMinLines,
        )

    private fun isCompactTabFiveLineRun(
        bands: List<LineBand>, compactRuns: List<TabGuardRun>, config: PreprocessConfig,
    ): Boolean {
        if (bands.size != 5 || compactRuns.isEmpty()) return false
        val spacing = (bands.last().y - bands.first().y) / 4.0
        if (spacing < config.compactTabGuardLineSpacingMinPx ||
            spacing > config.compactTabGuardLineSpacingMaxPx
        ) return false
        return compactRuns.any { tab ->
            bands.count { band ->
                tab.lineCenters.any { abs(it - band.y) <= config.compactTabGuardLineMatchTolerancePx }
            } >= config.compactTabGuardMinMatchedLines
        }
    }

    /**
     * V21-103：以 TAB 顶线为锚，找出紧贴其上方的“TAB 标注簇”（品位数字、扫弦箭头、连音弧等）
     * 的最上一行；没有紧贴的标注时返回 tabTop 本身。
     * 仅按与顶线的连接关系（相邻墨迹行段间空白 <= tabArtifactJoinGapPx）聚合，不把更远处的
     * 五线谱力度/踏板/P.M. 记号误判为 TAB。
     */
    private fun tabArtifactTop(
        p: GrayPage, angleDeg: Double, staffBottom: Int, tabTop: Int,
        xLeft: Int, xRight: Int, inkThreshold: Int, config: PreprocessConfig,
        spacingPx: Double,
    ): Int {
        if (tabTop <= staffBottom || xRight < xLeft) return tabTop
        val n = tabTop - staffBottom
        val ink = BooleanArray(n) { rowHasInk(p, angleDeg, staffBottom + it, xLeft, xRight, inkThreshold) }
        val runs = mutableListOf<IntArray>() // [start, endExclusive]
        var i = 0
        while (i < n) {
            if (!ink[i]) { i++; continue }
            val start = i
            while (i < n && ink[i]) i++
            runs += intArrayOf(staffBottom + start, staffBottom + i)
        }
        if (runs.isEmpty()) return tabTop
        var idx = runs.size - 1
        if (tabTop - runs[idx][1] > config.tabArtifactTouchGapPx) return tabTop
        var top = runs[idx][0]
        idx--
        // 18px 连接容差按 600dpi 线距标定；2380px 排印页线距约 14.5px 时按本条线距
        // 缩放（约半个线距），避免把 TAB 品位数字与紧邻的谱下力度行并成一个簇。
        // 600dpi 下线距 >=33px 时 ceil(0.55*spacing) >= 19，仍取原配置 18，保持原行为。
        val joinGap = minOf(
            config.tabArtifactJoinGapPx,
            max(2, ceil(spacingPx * 0.55).toInt()),
        )
        while (idx >= 0 && top - runs[idx][1] <= joinGap) {
            top = runs[idx][0]
            idx--
        }
        return top
    }

    private fun findLineBands(hist: IntArray, width: Int, config: PreprocessConfig): List<LineBand> {
        val threshold = max(6, ceil(width * config.staffRowInkCoverage).toInt())
        val out = mutableListOf<LineBand>()
        var y = 0
        while (y < hist.size) {
            if (hist[y] < threshold) { y++; continue }
            val start = y
            var weight = 0L
            var weighted = 0L
            while (y < hist.size && hist[y] >= threshold) {
                weight += hist[y].toLong()
                weighted += hist[y].toLong() * y.toLong()
                y++
            }
            if (weight > 0) {
                out += LineBand(weighted.toDouble() / weight.toDouble(), start, y)
            }
        }
        return out
    }

    /** 把相邻候选行带按“间隔近似相等”分成最大连续组；恰好 5 行为五线谱，6 行为 TAB 跳过。 */
    private fun classifyRuns(bands: List<LineBand>, config: PreprocessConfig): List<LineRun> {
        if (bands.size < 2) return emptyList()
        val out = mutableListOf<LineRun>()
        var i = 0
        while (i < bands.size - 1) {
            val firstGap = bands[i + 1].y - bands[i].y
            if (firstGap < config.minLineSpacingPx || firstGap > config.maxLineSpacingPx) {
                i++
                continue
            }
            var j = i + 2
            while (j < bands.size) {
                val gap = bands[j].y - bands[j - 1].y
                if (gap < config.minLineSpacingPx || gap > config.maxLineSpacingPx) break
                if (abs(gap - firstGap) > config.staffGapToleranceRatio * firstGap) break
                j++
            }
            val len = j - i
            if (len >= 2) out += LineRun(bands.subList(i, j))
            i = j
        }
        return out
    }

    /** 在去斜坐标里找五条谱线共同的横向墨迹范围 [minX,maxX]。 */
    private fun staffExtent(p: GrayPage, angleDeg: Double, bands: List<LineBand>, inkThreshold: Int): Pair<Int, Int> {
        var minX = p.width
        var maxX = -1
        for (x in 0 until p.width) {
            var ink = false
            for (b in bands) {
                if (sampleBilinear(p, angleDeg, x.toDouble(), b.y) < inkThreshold) { ink = true; break }
            }
            if (ink) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
            }
        }
        if (maxX < minX) return 0 to p.width - 1
        return minX to maxX
    }

    /** q 在去斜坐标；p=C+R(θ)(q-C) 后对原灰度页双线性采样，页外为白。 */
    private fun sampleBilinear(p: GrayPage, angleDeg: Double, qx: Double, qy: Double): Int {
        val rad = angleDeg * PI / 180.0
        val c = cos(rad)
        val s = sin(rad)
        val cx = (p.width - 1) / 2.0
        val cy = (p.height - 1) / 2.0
        val dx = qx - cx
        val dy = qy - cy
        val px = cx + c * dx - s * dy
        val py = cy + s * dx + c * dy
        return bilinear(p, px, py)
    }

    private fun bilinear(p: GrayPage, px: Double, py: Double): Int {
        val fx = floor(px)
        val fy = floor(py)
        val ix = fx.toInt()
        val iy = fy.toInt()
        val tx = px - fx
        val ty = py - fy
        fun at(x: Int, y: Int): Double =
            if (x in 0 until p.width && y in 0 until p.height) p[x, y].toDouble() else 255.0
        val v = at(ix, iy) * (1 - tx) * (1 - ty) +
            at(ix + 1, iy) * tx * (1 - ty) +
            at(ix, iy + 1) * (1 - tx) * ty +
            at(ix + 1, iy + 1) * tx * ty
        return v.roundToInt().coerceIn(0, 255)
    }

    private fun extractDeskewed(
        p: GrayPage, angleDeg: Double, left: Int, top: Int, right: Int, bottom: Int,
    ): GrayPage {
        val w = right - left
        val h = bottom - top
        val out = ByteArray(w * h)
        for (j in 0 until h) {
            for (i in 0 until w) {
                out[j * w + i] = sampleBilinear(p, angleDeg, (left + i).toDouble(), (top + j).toDouble()).toByte()
            }
        }
        return GrayPage(w, h, out)
    }

    /** 去斜坐标中某一行、限定 x 范围是否含墨迹；用于把符头/符干/加线纳入裁图。 */
    private fun rowHasInk(
        p: GrayPage, angleDeg: Double, qy: Int, leftX: Int, rightX: Int, inkThreshold: Int,
    ): Boolean {
        if (qy !in 0 until p.height) return false
        if (angleDeg == 0.0) {
            val base = qy * p.width
            for (x in leftX..rightX) {
                if ((p.pixels[base + x].toInt() and 255) < inkThreshold) return true
            }
            return false
        }
        for (x in leftX..rightX) {
            if (sampleBilinear(p, angleDeg, x.toDouble(), qy.toDouble()) < inkThreshold) return true
        }
        return false
    }

    private fun check(
        name: String, ok: Boolean, actual: String?, expected: String?, failMessage: String?,
    ): PageQualityCheck = PageQualityCheck(
        name = name,
        status = if (ok) "pass" else "fail",
        actual = actual,
        expected = expected,
        message = if (ok) null else failMessage,
    )

    private fun fmt(v: Double): String {
        val rounded = (v * 1000.0).roundToInt() / 1000.0
        val s = rounded.toString()
        return if (s.length > 10) s.substring(0, 10) else s
    }

    /** 参数全量参与哈希的稳定描述；新增字段必须同步加到这里。 */
    private fun configDescriptor(c: PreprocessConfig): String = listOf(
        "preprocessVersion=${c.preprocessVersion}",
        "targetRenderDpi=${c.targetRenderDpi}",
        "maxSystemsPerPage=${c.maxSystemsPerPage}",
        "minSystemHeightPx=${c.minSystemHeightPx}",
        "maxDeskewDeg=${c.maxDeskewDeg}",
        "deskewSkipBelowDeg=${c.deskewSkipBelowDeg}",
        "inkThreshold=${c.inkThreshold}",
        "backgroundNormalize=${c.backgroundNormalize}",
        "systemPaddingPx=${c.systemPaddingPx}",
        "minLineSpacingPx=${c.minLineSpacingPx}",
        "maxLineSpacingPx=${c.maxLineSpacingPx}",
        "minPageWidthPx=${c.minPageWidthPx}",
        "minPageHeightPx=${c.minPageHeightPx}",
        "minMeanLuminance=${c.minMeanLuminance}",
        "minContrastRange=${c.minContrastRange}",
        "blankContrastRange=${c.blankContrastRange}",
        "minSharpnessVariance=${c.minSharpnessVariance}",
        "staffRowInkCoverage=${c.staffRowInkCoverage}",
        "staffGapToleranceRatio=${c.staffGapToleranceRatio}",
        "staffLineMinRunRatio=${c.staffLineMinRunRatio}",
        "tabGuardRowInkCoverage=${c.tabGuardRowInkCoverage}",
        "tabGuardLineSpacingMinPx=${c.tabGuardLineSpacingMinPx}",
        "tabGuardLineSpacingMaxPx=${c.tabGuardLineSpacingMaxPx}",
        "tabGuardSpacingToleranceRatio=${c.tabGuardSpacingToleranceRatio}",
        "tabGuardMinLines=${c.tabGuardMinLines}",
        "tabGuardTopWeakCoverage=${c.tabGuardTopWeakCoverage}",
        "tabArtifactTouchGapPx=${c.tabArtifactTouchGapPx}",
        "tabArtifactJoinGapPx=${c.tabArtifactJoinGapPx}",
        "compactTabGuardLineSpacingMinPx=${c.compactTabGuardLineSpacingMinPx}",
        "compactTabGuardLineSpacingMaxPx=${c.compactTabGuardLineSpacingMaxPx}",
        "compactTabGuardMinLines=${c.compactTabGuardMinLines}",
        "compactTabGuardMinMatchedLines=${c.compactTabGuardMinMatchedLines}",
        "compactTabGuardLineMatchTolerancePx=${c.compactTabGuardLineMatchTolerancePx}",
        "horizontalPaddingPx=${c.horizontalPaddingPx}",
        "angleSearchMaxDeg=${c.angleSearchMaxDeg}",
        "angleCoarseStepDeg=${c.angleCoarseStepDeg}",
        "angleFineStepDeg=${c.angleFineStepDeg}",
        "angleFinalStepDeg=${c.angleFinalStepDeg}",
    ).joinToString(";")
}
