package com.guitarscore.app

import com.guitarscore.app.omr.sha256Hex
import kotlin.math.max
import kotlin.math.min

/**
 * 整改 E（手册「导入 / 扫描」两个入口）：相机拍一张谱面照片 → 尽量自动裁掉纸外背景 →
 * 单页 A4 PDF → 归档为原乐谱（只读）。原乐谱字节一旦入库不再修改。
 *
 * 相机与权限沿用 T-0507 已有的 `pickRecognitionSource(CAMERA)`（iOS 相机权限、
 * Android 相机应用都已在那边处理）；这里只负责拿到 JPEG 之后的裁剪与转 PDF。
 */
data class ScannedOriginal(val name: String, val bytes: ByteArray)

/** 像素坐标的裁切框（左上原点，宽高为正）。 */
data class ScanCropRect(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * 自动裁边的几何部分：在缩小的亮度图上判断纸张边界。
 *
 * 做法：Otsu 阈值把画面分成亮/暗两类，亮像素占多数的行/列组成纸张带；
 * 取行带与列带的交叉矩形，不再向外扩边距（纸外通常就是深色桌面，扩边距会把
 * 背景带进 PDF）。返回 null 表示「不裁」——纸面铺满整幅、亮区太小（可能只是反光）、
 * 或没有亮区时都保持原图。
 *
 * 这是启发式，不是透视校正：纸面倾斜时得到的是它的轴对齐外接矩形。
 * 不能把「没裁」当成失败——调用方始终会把原图转成 PDF 归档。
 *
 * @param luminance 行优先、每像素一个字节的亮度（0..255），尺寸为 [width]×[height]。
 */
fun scanPaperCropBounds(width: Int, height: Int, luminance: ByteArray): ScanCropRect? {
    if (width < 8 || height < 8 || luminance.size < width * height) return null
    val total = width * height

    // Otsu：在 0..255 里找使类间方差最大的阈值。
    val histogram = IntArray(256)
    for (i in 0 until total) histogram[luminance[i].toInt() and 0xFF]++
    var sumAll = 0.0
    for (value in 0..255) sumAll += value.toDouble() * histogram[value]
    var sumBright = 0.0
    var brightCount = 0
    var bestVariance = -1.0
    var threshold = 127
    for (value in 0..255) {
        brightCount += histogram[value]
        if (brightCount == 0) continue
        val darkCount = total - brightCount
        if (darkCount == 0) break
        sumBright += value.toDouble() * histogram[value]
        val meanBright = sumBright / brightCount
        val meanDark = (sumAll - sumBright) / darkCount
        val variance = brightCount.toDouble() * darkCount * (meanBright - meanDark) * (meanBright - meanDark)
        if (variance > bestVariance) {
            bestVariance = variance
            threshold = value
        }
    }
    // 阈值略往上抬一点，避免纸面阴影/压缩噪声被算成纸。
    val paperCutoff = (threshold + 8).coerceAtMost(255)

    val columnBright = IntArray(width)
    val rowBright = IntArray(height)
    for (y in 0 until height) {
        val offset = y * width
        for (x in 0 until width) {
            if ((luminance[offset + x].toInt() and 0xFF) > paperCutoff) {
                columnBright[x]++
                rowBright[y]++
            }
        }
    }

    // 一个方向至少 20% 的像素是亮的，才算「纸张带」。
    val columns = brightSpan(columnBright, (height * 0.20).toInt().coerceAtLeast(1)) ?: return null
    val rows = brightSpan(rowBright, (width * 0.20).toInt().coerceAtLeast(1)) ?: return null
    val boxWidth = columns.last - columns.first + 1
    val boxHeight = rows.last - rows.first + 1
    // 太小：更可能是反光/桌面物件，宁可不裁；几乎铺满：裁剪没有意义。
    if (boxWidth < width * 0.30 || boxHeight < height * 0.30) return null
    if (boxWidth >= width * 0.98 && boxHeight >= height * 0.98) return null

    val left = columns.first
    val top = rows.first
    val right = columns.last
    val bottom = rows.last
    val rect = ScanCropRect(left, top, right - left + 1, bottom - top + 1)
    if (rect.width >= width - 1 && rect.height >= height - 1) return null
    return rect
}

private fun brightSpan(counts: IntArray, needed: Int): IntRange? {
    var first = -1
    var last = -1
    for (index in counts.indices) {
        if (counts[index] >= needed) {
            if (first < 0) first = index
            last = index
        }
    }
    return if (first >= 0) first..last else null
}

/**
 * 把分析用小图的裁切框换算到原图像素，并夹在原图范围内。
 * 分析小图通常比原图小（拍照后缩到 ≤1024），直接拿小图坐标去裁会只裁到一角。
 */
fun scaleScanCropBounds(
    bounds: ScanCropRect,
    analysisWidth: Int,
    analysisHeight: Int,
    imageWidth: Int,
    imageHeight: Int,
): ScanCropRect {
    if (analysisWidth <= 0 || analysisHeight <= 0 || imageWidth <= 0 || imageHeight <= 0) {
        return ScanCropRect(0, 0, max(0, imageWidth), max(0, imageHeight))
    }
    val left = (bounds.x.toLong() * imageWidth / analysisWidth).toInt().coerceIn(0, imageWidth - 1)
    val top = (bounds.y.toLong() * imageHeight / analysisHeight).toInt().coerceIn(0, imageHeight - 1)
    val right = ((bounds.x + bounds.width).toLong() * imageWidth / analysisWidth).toInt()
        .coerceIn(left + 1, imageWidth)
    val bottom = ((bounds.y + bounds.height).toLong() * imageHeight / analysisHeight).toInt()
        .coerceIn(top + 1, imageHeight)
    // JPEG 与缩略图缩放会让紧贴纸边的像素混入纸外背景；换算到原图后向内收 2 像素，
    // 避免 PDF 边缘出现一圈黑线。框太小时不收，避免把内容裁没。
    val trim = if (min(right - left, bottom - top) > SCAN_CROP_EDGE_TRIM * 3) SCAN_CROP_EDGE_TRIM else 0
    return ScanCropRect(
        x = left + trim,
        y = top + trim,
        width = right - left - trim * 2,
        height = bottom - top - trim * 2,
    )
}

/** 换算到原图后从四边各收掉的像素数（见 [scaleScanCropBounds]）。 */
private const val SCAN_CROP_EDGE_TRIM = 2

/** 扫描 PDF 的文件名：内容绑定，同一张裁好的照片重复扫描不会产生多份。 */
fun scannedPdfName(pdfBytes: ByteArray): String = "扫描-${sha256Hex(pdfBytes).take(8)}.pdf"

/**
 * R57：给扫描得到的新原谱起一个用户读得懂、可区分的默认名。
 *
 * 存储仍按内容哈希生成 id，这份名字只用于曲库卡片、查看器和导出默认文件名。
 * 不覆盖用户已有的普通文件；只找已有「扫描原谱 N.pdf」里的最大号接着往下排。
 */
internal fun nextScannedOriginalName(existingNames: List<String>): String {
    val pattern = Regex("""^扫描原谱 (\d+)\.pdf$""")
    val last = existingNames.mapNotNull { name ->
        pattern.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
    }.maxOrNull() ?: 0
    return "扫描原谱 ${last + 1}.pdf"
}

/**
 * 平台侧：JPEG →（尽量自动裁边）→ 单页 A4 PDF（Android 中间转 JPEG 质量 90）。
 * 失败或平台不支持（JVM 只用于跑单测）返回 null；成功返回 PDF 字节。
 */
expect fun scanPhotoToPdf(jpegBytes: ByteArray): ByteArray?

/** 整个扫描归档流程：照片 → PDF → 文件名。失败返回 null，由界面提示改用相册/文件。 */
fun scannedOriginalFromPhoto(jpegBytes: ByteArray): ScannedOriginal? {
    if (jpegBytes.isEmpty()) return null
    val pdf = runCatching { scanPhotoToPdf(jpegBytes) }.getOrNull() ?: return null
    if (pdf.isEmpty()) return null
    return ScannedOriginal(scannedPdfName(pdf), pdf)
}
