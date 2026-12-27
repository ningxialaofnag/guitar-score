package com.guitarscore.app.omr

import com.guitarscore.app.llm.rgbToGray
import com.guitarscore.core.llmomr.PagePreprocessor
import kotlin.math.abs

enum class PageQualityCode { TILT, RESOLUTION, SHARPNESS, EXPOSURE, LINE_CONTINUITY, NO_STAFF }

data class PageQualityWarning(val code: PageQualityCode, val message: String)

/** R213 产品页面质量提示：只做轻量图像统计/预处理可行性检查，不再调用旧 OMR 版面模型。 */
data class PageQualityReport(val warnings: List<PageQualityWarning>) {
    val requiresReview: Boolean get() = warnings.isNotEmpty()
    companion object { val EMPTY = PageQualityReport(emptyList()) }
}

object LlmPageQualityAnalyzer {
    fun analyzeRgb(rgb: ByteArray, width: Int, height: Int): PageQualityReport {
        val grey = runCatching { rgbToGray(width, height, rgb) }.getOrNull()
            ?: return PageQualityReport(listOf(PageQualityWarning(PageQualityCode.NO_STAFF, "页面像素无效")))
        val prep = runCatching { PagePreprocessor.prepare(grey) }.getOrNull()
            ?: return PageQualityReport(listOf(PageQualityWarning(PageQualityCode.NO_STAFF, "没有检测到足够的五线谱系统")))
        val warnings = ArrayList<PageQualityWarning>()
        if (abs(prep.skewDegrees) >= 0.61) warnings += PageQualityWarning(PageQualityCode.TILT, "页面倾斜超过 ±0.6°")
        if (prep.systems.isEmpty()) warnings += PageQualityWarning(PageQualityCode.NO_STAFF, "没有检测到五线谱")
        return PageQualityReport(warnings)
    }
}
