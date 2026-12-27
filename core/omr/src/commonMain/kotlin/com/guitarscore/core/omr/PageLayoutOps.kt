package com.guitarscore.core.omr

import kotlin.math.max
import kotlin.math.min

/**
 * 按版面切分结果生成「只含某一类系统」的页面：把不属于目标类别的系统内容带涂白，
 * **保持原页尺寸与坐标系**。
 *
 * 为什么要保持整页尺寸而不是直接把 [StaffSystem.band] 裁出来喂模型：oemer 的预处理按
 * 「整页目标 3.675M 像素」缩放（见 [OmrPreprocessor]），单系统带往往很扁（1240×99 量级），
 * 直接缩放会被放大到 6783×541 这种极端长宽比；保持整页宽高比只把 TAB 区域涂白，
 * 五线谱系统的几何与页面一致，模型输入尺寸也与整页一致。
 *
 * 识别范围只有五线谱：TAB 区域必须涂白，既不送五线谱引擎，也不做 TAB 识别
 *（详细方案 v1.3 §6.3.1，六线谱只由算法生成）。
 *
 * 只对 `band` 内像素涂白；[PageLayout.systems] 之外的内容（标题、文字等）原样保留。
 */
fun notationOnlyPage(image: GrayImage, layout: PageLayout): GrayImage =
    maskSystems(image, layout) { system -> system.kind != StaffKind.NOTATION }

/**
 * 只涂白 [StaffKind.TAB] 系统，[StaffKind.NOTATION] 与 [StaffKind.UNKNOWN] 都原样保留。
 *
 * 与 [notationOnlyPage] 的区别只在 UNKNOWN：版面检测把缺线/多线/被判掉的 4–6 线组归为
 * UNKNOWN，其中很可能是扫描质量差的真五线谱（10 页真实老扫描里 4 页正是这样）。对 homr
 * 管线把 UNKNOWN 也涂白会整段丢掉音乐；homr 自带的谱表检测能处理这些系统。TAB 仍绝不
 * 送识别，守住「TAB 只由算法生成」的红线。
 */
fun tabOnlyPage(image: GrayImage, layout: PageLayout): GrayImage =
    maskSystems(image, layout) { system -> system.kind == StaffKind.TAB }

private fun maskSystems(
    image: GrayImage,
    layout: PageLayout,
    whiten: (StaffSystem) -> Boolean,
): GrayImage {
    require(image.width == layout.pageWidth && image.height == layout.pageHeight) {
        "页面尺寸 ${image.width}x${image.height} 与版面切分结果 ${layout.pageWidth}x${layout.pageHeight} 不一致"
    }
    val out = image.pixels.copyOf()
    for (system in layout.systems) {
        if (!whiten(system)) continue
        val band = system.band
        val top = max(0, band.top)
        val bottom = min(image.height, band.bottom)
        val left = max(0, band.left)
        val right = min(image.width, band.right)
        if (bottom <= top || right <= left) continue
        for (y in top until bottom) {
            val rowStart = y * image.width + left
            out.fill(255.toByte(), rowStart, rowStart + (right - left))
        }
    }
    return GrayImage(image.width, image.height, out)
}
