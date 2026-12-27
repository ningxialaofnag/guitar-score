/*
 * Kotlin port of homr 1.0.0 staff_parsing.py image preparation:
 * _calculate_region, prepare_staff_image, _dewarp_staff, remove_black_contours_at_edges_of_image.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Mapping from staff-image coordinates back to the preprocessed page coordinates. */
class HomrStaffMapping(
    private val dewarp: HomrStaffDewarping,
    private val canvasYOffset: Int,
    private val beforeCanvasWidth: Int,
    private val beforeCanvasHeight: Int,
    private val contentWidth: Int,
    private val contentHeight: Int,
    private val crop2X: Int,
    private val crop2Y: Int,
    private val crop1X: Int,
    private val crop1Y: Int,
    private val pageWidth: Int,
    private val pageHeight: Int,
    private val resizedPageWidth: Int,
    private val resizedPageHeight: Int,
) {
    /** Point in the prepared 1280x256 staff image -> point in the preprocessed page. */
    fun toPage(x: Double, y: Double): HomrPoint {
        var px = x
        var py = y - canvasYOffset
        px = px * beforeCanvasWidth / contentWidth
        py = py * beforeCanvasHeight / contentHeight
        px += crop2X
        py += crop2Y
        var p = dewarp.undewarpPoint(HomrPoint(px, py))
        px = p.x + crop1X
        py = p.y + crop1Y
        val scaleX = resizedPageWidth.toDouble() / pageWidth.toDouble()
        val scaleY = resizedPageHeight.toDouble() / pageHeight.toDouble()
        return HomrPoint(px / scaleX, py / scaleY)
    }
}

class HomrPreparedStaff(
    val image: GrayImage,
    val staff: HomrStaff,
    val mapping: HomrStaffMapping,
)

object HomrStaffParsing {
    /** crop_image_and_return_new_top: rounds/clamps the rectangle and returns the new top-left. */
    fun cropImageAndReturnNewTop(image: GrayImage, x1: Double, y1: Double, x2: Double, y2: Double): Pair<GrayImage, Pair<Int, Int>> {
        val xMin = min(x1, x2)
        val xMax = max(x1, x2)
        val yMin = min(y1, y2)
        val yMax = max(y1, y2)
        fun limitX(v: Double): Int = max(0, min(image.width - 1, roundPython(v).toInt()))
        fun limitY(v: Double): Int = max(0, min(image.height - 1, roundPython(v).toInt()))
        val x1l = limitX(xMin)
        val y1l = limitY(yMin)
        val x2l = limitX(xMax)
        val y2l = limitY(yMax)
        require(x2l > x1l && y2l > y1l) { "empty crop: ($x1l,$y1l)-($x2l,$y2l)" }
        val w = x2l - x1l
        val h = y2l - y1l
        val pixels = ByteArray(w * h)
        for (row in 0 until h) {
            val src = (y1l + row) * image.width + x1l
            image.pixels.copyInto(pixels, row * w, src, src + w)
        }
        return GrayImage(w, h, pixels) to (x1l to y1l)
    }

    /** _calculate_region. */
    fun calculateRegion(staff: HomrStaff, regions: HomrStaffRegions): DoubleArray {
        val unit = staff.averageUnitSize
        val xMin = staff.minX - 2 * unit
        val xMax = staff.maxX + 2 * unit
        val yMin = max(staff.minY - 4 * unit, regions.getStartOfClosestStaffAbove(staff))
        val yMax = min(staff.maxY + 4 * unit, regions.getStartOfClosestStaffBelow(staff))
        return doubleArrayOf(xMin.toInt().toDouble(), yMin.toInt().toDouble(), xMax.toInt().toDouble(), yMax.toInt().toDouble())
    }

    /** remove_black_contours_at_edges_of_image (works on a mutable copy of [gray]). */
    fun removeBlackContoursAtEdgesOfImage(grayIn: GrayImage, unitSize: Double): GrayImage {
        val width = grayIn.width
        val height = grayIn.height
        val gray = grayIn.pixels.copyOf()
        val threshMask = ByteArray(width * height)
        for (i in gray.indices) {
            val v = gray[i].toInt() and 0xFF
            threshMask[i] = if (v <= 97) 1 else 0
        }
        val contours = HomrContours.findContours(threshMask, width, height)
        val threshold = 2 * unitSize
        for (cnt in contours) {
            if (cnt.isEmpty()) continue
            val minX = cnt.minOf { it.x }.toInt()
            val minY = cnt.minOf { it.y }.toInt()
            val maxX = cnt.maxOf { it.x }.toInt()
            val maxY = cnt.maxOf { it.y }.toInt()
            val w = maxX - minX + 1
            val h = maxY - minY + 1
            if (w < threshold || h < threshold) continue
            val atEdge = minX == 0 || minY == 0 || minX + w == width || minY + h == height
            if (!atEdge) continue
            // Python: average of (255-thresh_binary) where ink is 255; mean < 127 -> skip.
            var ink = 0
            for (y in minY until minY + h) {
                val row = y * width
                for (x in minX until minX + w) if (threshMask[row + x].toInt() != 0) ink++
            }
            val average = ink * 255.0 / (w * h)
            if (average < 127.0) continue
            for (y in minY until minY + h) {
                val row = y * width
                for (x in minX until minX + w) gray[row + x] = 0xFF.toByte()
            }
        }
        return GrayImage(width, height, gray)
    }

    /** prepare_staff_image: returns the 1280x256 staff image, transformed staff and mapping. */
    fun prepareStaffImage(
        staffIn: HomrStaff,
        staffImageIn: GrayImage,
        regions: HomrStaffRegions,
        stageSink: ((String, GrayImage) -> Unit)? = null,
    ): HomrPreparedStaff {
        val region = calculateRegion(staffIn, regions)
        val regionW = (region[2] - region[0]).toInt()
        val regionH = (region[3] - region[1]).toInt()
        val imageDimensions = HomrTrOmrCanvas.getTrOmrCanvasSize(regionW, regionH)
        val newW = imageDimensions.width
        val newH = imageDimensions.height
        val scalingFactor = newH.toDouble() / (region[3] - region[1])
        val pageShapeW = staffImageIn.width
        val pageShapeH = staffImageIn.height
        val resizedW = (staffImageIn.width * scalingFactor).toInt()
        val resizedH = (staffImageIn.height * scalingFactor).toInt()
        var staffImage = HomrOpenCvResize.resizeLinear(staffImageIn, resizedW, resizedH)

        val scaledRegion = DoubleArray(4) { roundPython(region[it] * scalingFactor) }
        val regionStep1 = doubleArrayOf(
            scaledRegion[0] - 10, scaledRegion[1] - 50,
            scaledRegion[2] + 10, scaledRegion[3] + 50,
        )
        val (cropped1, topLeft1) = cropImageAndReturnNewTop(staffImage, regionStep1[0], regionStep1[1], regionStep1[2], regionStep1[3])
        stageSink?.invoke("crop1", cropped1)
        val regionStep2 = doubleArrayOf(
            scaledRegion[0] - topLeft1.first, scaledRegion[1] - topLeft1.second,
            scaledRegion[2] - topLeft1.first, scaledRegion[3] - topLeft1.second,
        )
        val topLeftScaled = doubleArrayOf(topLeft1.first / scalingFactor, topLeft1.second / scalingFactor)

        // _dewarp_staff(staff, None, top_left_top_left, scaling_factor)
        var staff = staffIn.transformCoordinates { x, y ->
            val nx = x - topLeftScaled[0]
            val ny = y - topLeftScaled[1]
            nx * scalingFactor to ny * scalingFactor
        }
        val dewarp = dewarpStaffImage(cropped1.pixels, cropped1.width, cropped1.height, staff)
        val dewarped = dewarp.dewarp(cropped1.pixels, cropped1.width, cropped1.height, fillColor = 1)
        val dewarpedImage = GrayImage(cropped1.width, cropped1.height, dewarped)
        stageSink?.invoke("dewarped", dewarpedImage)
        val (cropped2, topLeft2) = cropImageAndReturnNewTop(
            dewarpedImage, regionStep2[0], regionStep2[1], regionStep2[2], regionStep2[3],
        )
        stageSink?.invoke("crop2", cropped2)
        val cleaned = removeBlackContoursAtEdgesOfImage(cropped2, staff.averageUnitSize)
        stageSink?.invoke("cleaned", cleaned)
        val beforeCanvasW = cleaned.width
        val beforeCanvasH = cleaned.height
        val canvasImage = HomrTrOmrCanvas.centerImageOnCanvas(cleaned, newW, newH)
        val canvasYOffset = HomrTrOmrCanvas.canvasYOffset(newH)
        val scaleX = newW.toDouble() / beforeCanvasW.toDouble()
        val scaleY = newH.toDouble() / beforeCanvasH.toDouble()
        staff = staff.transformCoordinates { x, y ->
            val p = dewarp.dewarpPoint(HomrPoint(x, y))
            (p.x - topLeft2.first) * scaleX to (p.y - topLeft2.second) * scaleY + canvasYOffset
        }
        val mapping = HomrStaffMapping(
            dewarp = dewarp,
            canvasYOffset = canvasYOffset,
            beforeCanvasWidth = beforeCanvasW,
            beforeCanvasHeight = beforeCanvasH,
            contentWidth = newW,
            contentHeight = newH,
            crop2X = topLeft2.first,
            crop2Y = topLeft2.second,
            crop1X = topLeft1.first,
            crop1Y = topLeft1.second,
            pageWidth = pageShapeW,
            pageHeight = pageShapeH,
            resizedPageWidth = resizedW,
            resizedPageHeight = resizedH,
        )
        return HomrPreparedStaff(canvasImage, staff, mapping)
    }
}
