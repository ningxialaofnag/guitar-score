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
 * S1 初始参数，全部可配置。版本号/参数哈希必须写入 PageManifest.stage_versions。
 * 这些是待标定初始值，不是已测得阈值；标定结果见 docs/recognition-v2.1/S1-CALIBRATION.md。
 */
data class PreprocessConfig(
    val preprocessVersion: String = "v21-s1-0.1",
    val targetRenderDpi: Double = 600.0,
    val maxSystemsPerPage: Int = 12,
    val minSystemHeightPx: Int = 40,
    val maxDeskewDeg: Double = 0.6,
    val deskewSkipBelowDeg: Double = 0.1,
    val inkThreshold: Int = 180,
    val backgroundNormalize: Boolean = true,
    val systemPaddingPx: Int = 28,
    val minLineSpacingPx: Double = 6.0,
    val maxLineSpacingPx: Double = 40.0,
    /** 以下为 S1-0.1 初始阈值；必须先由 S1-CALIBRATION 的 A/B 实测修订，不能当作已标定结论。 */
    val minPageWidthPx: Int = 600,
    val minPageHeightPx: Int = 800,
    val minMeanLuminance: Double = 40.0,
    val minContrastRange: Int = 28,
    val blankContrastRange: Int = 3,
    val minSharpnessVariance: Double = 40.0,
    val staffRowInkCoverage: Double = 0.12,
    val staffGapToleranceRatio: Double = 0.18,
    val horizontalPaddingPx: Int = 28,
    val angleSearchMaxDeg: Double = 3.0,
    val angleCoarseStepDeg: Double = 0.08,
    val angleFineStepDeg: Double = 0.02,
    val angleFinalStepDeg: Double = 0.005,
)
