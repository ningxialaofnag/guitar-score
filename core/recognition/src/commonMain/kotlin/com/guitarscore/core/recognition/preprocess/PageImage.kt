package com.guitarscore.core.recognition.preprocess

/** 8-bit grayscale page/crop. Pure KMP; host decodes and injects pixels. */
class GrayPage(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0) { "宽高必须为正" }
        require(pixels.size == width * height) { "像素数必须为 width*height" }
    }

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 255

    fun crop(x0: Int, y0: Int, x1: Int, y1: Int): GrayPage {
        require(x0 >= 0 && y0 >= 0 && x1 <= width && y1 <= height && x1 > x0 && y1 > y0) { "非法裁切框" }
        val w = x1 - x0
        val h = y1 - y0
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            pixels.copyInto(out, y * w, (y0 + y) * width + x0, (y0 + y) * width + x1)
        }
        return GrayPage(w, h, out)
    }
}

/**
 * S1 参数，全部可配置。版本号/参数哈希必须写入 PageManifest.stage_versions。
 * v21-s1-0.2 的阈值/算法按 V21-103 真实 15 页清晰样本标定，口径与局限见
 * docs/recognition-v2.1/S1-CALIBRATION.md（只代表该样本，不代表所有扫描/拍照条件）。
 */
data class PreprocessConfig(
    val preprocessVersion: String = "v21-s1-0.2",
    val targetRenderDpi: Double = 600.0,
    val maxSystemsPerPage: Int = 12,
    val minSystemHeightPx: Int = 40,
    val maxDeskewDeg: Double = 0.6,
    val deskewSkipBelowDeg: Double = 0.1,
    val inkThreshold: Int = 180,
    /** 0.1/0.2 均未实现背景归一，默认显式关闭，避免把保留字段当成已执行步骤。 */
    val backgroundNormalize: Boolean = false,
    val systemPaddingPx: Int = 28,
    val minLineSpacingPx: Double = 6.0,
    val maxLineSpacingPx: Double = 40.0,
    /** S1-0.2：按 V21-103 真实 15 页 A/B 修订的阈值；边界与证据见 S1-CALIBRATION.md。 */
    val minPageWidthPx: Int = 600,
    val minPageHeightPx: Int = 800,
    val minMeanLuminance: Double = 40.0,
    val minContrastRange: Int = 28,
    val blankContrastRange: Int = 3,
    val minSharpnessVariance: Double = 40.0,
    /** 行墨水覆盖门槛：只统计长度 >= 页宽 * staffLineMinRunRatio 的连续墨迹段。 */
    val staffRowInkCoverage: Double = 0.70,
    /** 真实页面有 29/33px 的整数栅格交替，允许同一谱表相邻线距相对首个线距偏差至 25%。 */
    val staffGapToleranceRatio: Double = 0.25,
    /** 连续墨迹最短长度占页宽的比例：过滤符杠/符干组成的短横块，同时保留 83% 页宽的合成谱线。 */
    val staffLineMinRunRatio: Double = 0.10,
    /**
     * V21-103 TAB 隔离：整页行墨迹投影里找“至少 tabGuardMinLines 条等距长横线”（线距 38–60px、
     * 相对首距偏差 <= tabGuardSpacingToleranceRatio）的六线谱结构；顶线可能被数字打断而覆盖偏低，
     * 用 tabGuardTopWeakCoverage 弱阈值保留候选。再以顶线为锚向上聚合紧贴的品位数字/扫弦箭头
     * 标注簇（tabArtifactTouchGapPx / tabArtifactJoinGapPx），裁图下沿止于簇首行之前。
     */
    val tabGuardRowInkCoverage: Double = 0.55,
    val tabGuardLineSpacingMinPx: Double = 38.0,
    val tabGuardLineSpacingMaxPx: Double = 60.0,
    val tabGuardSpacingToleranceRatio: Double = 0.22,
    val tabGuardMinLines: Int = 4,
    /** 顶线被数字打断时覆盖偏低（真实页约 0.45–0.85），候选带使用弱阈值。 */
    val tabGuardTopWeakCoverage: Double = 0.35,
    /** TAB 顶线以上的品位数字/扫弦箭头与顶线最多相隔这些行即视为同一 TAB 标注簇。 */
    val tabArtifactTouchGapPx: Int = 2,
    /** 同一 TAB 标注簇内（数字、箭头、连音弧）相邻墨迹行段允许的最大空白行数。 */
    val tabArtifactJoinGapPx: Int = 18,
    /**
     * 2380px 排印页路径的紧凑 TAB 护栏。600dpi 样本的 38–60px 范围在 2380px
     * 下缩为约 18.2–28.8px；只在原始行墨迹里同时找到至少六条等距线，且五线谱
     * 候选至少四条线与其对齐时，才把该候选认作 TAB。600dpi 的既有护栏不变。
     */
    val compactTabGuardLineSpacingMinPx: Double = 18.2,
    val compactTabGuardLineSpacingMaxPx: Double = 28.8,
    val compactTabGuardMinLines: Int = 6,
    val compactTabGuardMinMatchedLines: Int = 4,
    val compactTabGuardLineMatchTolerancePx: Double = 5.0,
    val horizontalPaddingPx: Int = 28,
    val angleSearchMaxDeg: Double = 3.0,
    val angleCoarseStepDeg: Double = 0.08,
    val angleFineStepDeg: Double = 0.02,
    val angleFinalStepDeg: Double = 0.005,
)
