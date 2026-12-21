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
 * S1 纯 KMP 页面预处理（V21-102）。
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
        val foundRuns = classifyRuns(findLineBands(rowInkProfile(raw, estimated, config.inkThreshold), raw.width, config), config)
        val detectedStaff = foundRuns.count { it.bands.size == 5 }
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
        val bands = findLineBands(rowInkProfile(raw, angle, config.inkThreshold), raw.width, config)
        val runs = classifyRuns(bands, config)
        val staffs = runs.filter { it.bands.size == 5 }
        val tabCount = runs.count { it.bands.size == 6 }
        if (angle != 0.0) warnings += "已去斜 ${fmt(angle)}°（小角度重采样，仅作用于派生裁图，原图像素未改）。"
        if (tabCount > 0) warnings += "已跳过 $tabCount 个六线谱（TAB）区域，不送入 S2。"
        val systems = mutableListOf<ManifestSystem>()
        val crops = linkedMapOf<String, GrayPage>()
        val pngs = linkedMapOf<String, ByteArray>()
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
            var bottomInk = last.end
            blank = 0
            qy = last.end
            steps = 0
            while (qy < raw.height && blank <= gapAllow && steps < maxExtension) {
                if (rowHasInk(raw, angle, qy, extent.first, extent.second, config.inkThreshold)) {
                    bottomInk = qy + 1
                    blank = 0
                } else {
                    blank++
                }
                qy++
                steps++
            }
            val top = max(0, topInk - config.systemPaddingPx)
            val bottom = minOf(raw.height, bottomInk + config.systemPaddingPx)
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
        }
        if (systems.isEmpty()) {
            warnings += "未找到满足线距约束的完整五线谱系统；无谱页跳过，不送入 S2。"
            return result(
                "skipped", noStaff = true, currentChecks = checks.toList(),
                currentWarnings = warnings.toList(),
            )
        }
        return result("pass", systems = systems, crops = crops, pngs = pngs)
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

    /** 去斜坐标 q 的行墨水投影；q -> p = C+R(θ)(q-C) 用最近邻，避免插值把细线冲淡。 */
    private fun rowInkProfile(p: GrayPage, angleDeg: Double, inkThreshold: Int): IntArray {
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
                if (ix in 0 until p.width && iy in 0 until p.height) {
                    if ((p.pixels[iy * p.width + ix].toInt() and 255) < inkThreshold) count++
                }
                px += c
                py += s
            }
            out[qy] = count
        }
        return out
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
        "horizontalPaddingPx=${c.horizontalPaddingPx}",
        "angleSearchMaxDeg=${c.angleSearchMaxDeg}",
        "angleCoarseStepDeg=${c.angleCoarseStepDeg}",
        "angleFineStepDeg=${c.angleFineStepDeg}",
        "angleFinalStepDeg=${c.angleFinalStepDeg}",
    ).joinToString(";")
}
