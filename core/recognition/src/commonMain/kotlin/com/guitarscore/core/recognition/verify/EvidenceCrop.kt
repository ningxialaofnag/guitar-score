package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.PageGeometry
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** 原页像素坐标的整数框，右/下为外边界。 */
data class PixelBox(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
    init {
        require(x0 >= 0 && y0 >= 0 && x1 > x0 && y1 > y0) { "非法 PixelBox: $this" }
    }

    val width: Int get() = x1 - x0
    val height: Int get() = y1 - y0
}

data class EvidenceCropConfig(
    /** 局部高清裁图向左右各扩几个原谱小节。 */
    val neighborMeasures: Int = 1,
    val horizontalPaddingLineSpacings: Double = 2.0,
    val verticalPaddingLineSpacings: Double = 2.0,
) {
    init {
        require(neighborMeasures >= 0) { "neighborMeasures 不能为负" }
        require(horizontalPaddingLineSpacings >= 0 && verticalPaddingLineSpacings >= 0) { "padding 不能为负" }
    }
}

/**
 * 从原页（renderDpi 像素）直接裁出的局部证据图。
 *
 * `pixelsSha256` 是灰度像素载荷的纯 KMP 摘要；`pngBytes`/`pngSha256` 是同一裁图经
 * 确定性无损 PNG 编码后的字节及字节哈希，后者可直接写入 S4 修正审计的 evidence_crop_sha256。
 */
data class EvidenceCrop(
    val redPointId: String,
    val pageIndex: Int,
    val systemId: String,
    val pixelBox: PixelBox,
    val bboxInPage: BBox,
    val includedMeasures: List<Int>,
    val pixels: GrayPage,
    val pixelsSha256: String,
    val pngBytes: ByteArray,
    val pngSha256: String,
)

/**
 * V21-401 局部高清裁图：只用程序已验证的 ManifestSystem.transform 把行内坐标回投原页，
 * 再直接从原页像素裁切；不使用模型自报 bbox 决定全页坐标，不重采样、不扩大伪造范围。
 */
class EvidenceCropPlanner(
    private val config: EvidenceCropConfig = EvidenceCropConfig(),
) {
    fun crop(
        page: GrayPage,
        manifest: PageManifest,
        line: LineResult,
        redPoint: RedPoint,
    ): EvidenceCrop {
        require(manifest.pageIndex == redPoint.pageIndex) { "红点页序号与 manifest 不一致" }
        require(line.systemId == redPoint.systemId) { "红点 systemId 与 LineResult 不一致" }
        require(page.width == manifest.source.widthPx && page.height == manifest.source.heightPx) {
            "传入页面不是 manifest.source 的原页栅格：page=${page.width}x${page.height}, " +
                "manifest=${manifest.source.widthPx}x${manifest.source.heightPx}"
        }
        val system = manifest.systems.firstOrNull { it.systemId == line.systemId }
            ?: error("manifest 中没有系统 ${line.systemId}")
        val localByMeasure = localBoxesByMeasure(line, system)
        val measureIndex = redPoint.measure?.let { number -> line.measures.indexOfFirst { it.number == number } } ?: -1
        val includedIndices = when {
            measureIndex < 0 -> line.measures.indices.toList()
            else -> {
                val from = max(0, measureIndex - config.neighborMeasures)
                val to = min(line.measures.lastIndex, measureIndex + config.neighborMeasures)
                (from..to).toList()
            }
        }
        val boxes = mutableListOf<BBox>()
        if (measureIndex >= 0) {
            for (i in includedIndices) localByMeasure[line.measures[i].number]?.let { boxes.add(it) }
        } else {
            boxes += localByMeasure.values
        }
        redPoint.bboxInPage?.let { boxes += it }
        val base = boxes.reduceOrNull(::union) ?: system.bboxInPage
        val padX = system.lineSpacingPx * config.horizontalPaddingLineSpacings
        val padY = system.lineSpacingPx * config.verticalPaddingLineSpacings
        val px0 = floor(base.x0 - padX).toInt().coerceIn(0, page.width - 1)
        val py0 = floor(base.y0 - padY).toInt().coerceIn(0, page.height - 1)
        val px1 = ceil(base.x1 + padX).toInt().coerceIn(px0 + 1, page.width)
        val py1 = ceil(base.y1 + padY).toInt().coerceIn(py0 + 1, page.height)
        require(px1 > px0 && py1 > py0) { "红点 bbox 与原页没有相交区域" }
        val pixelBox = PixelBox(px0, py0, px1, py1)
        val cropped = page.crop(px0, py0, px1, py1)
        val png = GrayPng.encode(cropped)
        return EvidenceCrop(
            redPointId = redPoint.id,
            pageIndex = manifest.pageIndex,
            systemId = line.systemId,
            pixelBox = pixelBox,
            bboxInPage = BBox(px0.toDouble(), py0.toDouble(), px1.toDouble(), py1.toDouble()),
            includedMeasures = includedIndices.map { line.measures[it].number },
            pixels = cropped,
            pixelsSha256 = Sha256.hex(cropped.pixels),
            pngBytes = png,
            pngSha256 = Sha256.hex(png),
        )
    }

    private fun localBoxesByMeasure(line: LineResult, system: ManifestSystem): Map<Int, BBox> {
        val out = LinkedHashMap<Int, BBox>()
        for (m in line.measures) {
            val boxes = mutableListOf<BBox>()
            for (e in m.events) map(system, e.bbox)?.let { boxes += it }
            for (t in m.texts) map(system, t.bbox)?.let { boxes += it }
            for (s in m.unknownSymbols) map(system, s.bbox)?.let { boxes += it }
            for (u in line.uncertainties) if (u.measure == m.number) u.bbox?.let { map(system, it)?.let { box -> boxes += box } }
            boxes.reduceOrNull(::union)?.let { out[m.number] = it }
        }
        return out
    }

    private fun map(system: ManifestSystem, local: BBox): BBox? {
        if ((local.x1 - local.x0) <= 0.0 || (local.y1 - local.y0) <= 0.0) return null
        val mapped = PageGeometry.lineBoxToPage(system.transform, system.cropSizePx[0], system.cropSizePx[1], local)
        // 模型自报 bbox 不得直接作为裁图依据：先经 manifest transform 映射，再核对仍位于
        // S1 程序验证过的 system.bboxInPage 内（0.5px 浮点容差）。不通过就不用该框。
        val s = system.bboxInPage
        val tol = 0.5
        if (mapped.x0 < s.x0 - tol || mapped.y0 < s.y0 - tol || mapped.x1 > s.x1 + tol || mapped.y1 > s.y1 + tol) return null
        return mapped
    }

    private fun union(a: BBox, b: BBox): BBox =
        BBox(min(a.x0, b.x0), min(a.y0, b.y0), max(a.x1, b.x1), max(a.y1, b.y1))
}
