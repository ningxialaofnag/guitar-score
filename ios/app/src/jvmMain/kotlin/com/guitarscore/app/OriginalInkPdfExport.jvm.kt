package com.guitarscore.app

import com.guitarscore.app.annotation.OriginalInkStroke

/** JVM 只跑纯逻辑单测，不装 PDF 绘制库；带批注的原生 PDF 导出在 iOS / Android 实现。 */
actual fun bakeOriginalInkIntoPdf(
    name: String,
    bytes: ByteArray,
    strokes: List<OriginalInkStroke>,
): ByteArray? = null
