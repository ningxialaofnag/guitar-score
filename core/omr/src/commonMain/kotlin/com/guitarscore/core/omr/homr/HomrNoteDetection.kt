/*
 * Kotlin port of homr 1.0.0 note_detection.py and bar_line_detection.py.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs

private fun roundEven(v: Double): Int = roundPython(v).toInt()

private fun adjustBbox(bbox: IntArray, noteheads: ByteArray, width: Int, height: Int): IntArray {
    var y0 = maxOf(bbox[1], 0)
    var y1 = minOf(bbox[3], height)
    var x0 = maxOf(bbox[0], 0)
    var x1 = minOf(bbox[2], width)
    if (y1 <= y0 || x1 <= x0) return bbox
    var top = Int.MAX_VALUE
    var bottom = Int.MIN_VALUE
    for (y in y0 until y1) {
        val row = y * width
        for (x in x0 until x1) {
            if (noteheads[row + x].toInt() != 0) {
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (top == Int.MAX_VALUE) return bbox
    return intArrayOf(bbox[0], top - 1, bbox[2], bottom + 1)
}

private fun centerOf(bbox: IntArray): Pair<Int, Int> {
    val cy = roundEven((bbox[1] + bbox[3]) / 2.0)
    val cx = roundEven((bbox[0] + bbox[2]) / 2.0)
    return cx to cy
}

private fun checkBboxSize(bbox: IntArray, noteheads: ByteArray, width: Int, height: Int, unitSize: Double): List<IntArray> {
    val w = bbox[2] - bbox[0]
    val h = bbox[3] - bbox[1]
    val (cenX, _) = centerOf(bbox)
    val noteW = 1.285714 * unitSize
    val noteH = unitSize
    var newBbox = ArrayList<IntArray>()
    if (abs(w - noteW) > abs(w - noteW * 2)) {
        val left0 = intArrayOf(bbox[0], bbox[1], cenX, bbox[3])
        val right0 = intArrayOf(cenX, bbox[1], bbox[2], bbox[3])
        val left = adjustBbox(left0, noteheads, width, height)
        val right = adjustBbox(right0, noteheads, width, height)
        newBbox.addAll(checkBboxSize(left, noteheads, width, height, unitSize))
        newBbox.addAll(checkBboxSize(right, noteheads, width, height, unitSize))
    }
    if (newBbox.isNotEmpty()) {
        val tmp = ArrayList<IntArray>()
        for (box in newBbox) tmp.addAll(checkBboxSize(box, noteheads, width, height, unitSize))
        newBbox = tmp
    } else {
        val numNotes = roundEven(h / noteH)
        if (numNotes > 0) {
            val subH = h / numNotes
            for (i in 0 until numNotes) {
                newBbox.add(intArrayOf(bbox[0], roundEven(bbox[1] + i * subH.toDouble()), bbox[2], roundEven(bbox[1] + (i + 1) * subH.toDouble())))
            }
        }
    }
    return newBbox
}

private fun splitClumpsOfNoteheads(
    notehead: HomrNoteheadWithStem,
    noteheads: ByteArray,
    width: Int,
    height: Int,
    staff: HomrStaff,
): List<HomrNoteheadWithStem> {
    val b = notehead.notehead
    val bbox = intArrayOf(
        (b.cx - b.width / 2).toLong().toInt(),
        (b.cy - b.height / 2).toLong().toInt(),
        (b.cx + b.width / 2).toLong().toInt(),
        (b.cy + b.height / 2).toLong().toInt(),
    )
    val splitBoxes = checkBboxSize(bbox, noteheads, width, height, staff.averageUnitSize)
    if (splitBoxes.size <= 1) return listOf(notehead)
    val result = ArrayList<HomrNoteheadWithStem>()
    for (box in splitBoxes) {
        val (cx, cy) = centerOf(box)
        val sizeW = (box[2] - box[0]).toDouble()
        val sizeH = (box[3] - box[1]).toDouble()
        val raw = RawEllipse(cx.toDouble(), cy.toDouble(), sizeW, sizeH, 0.0)
        result.add(HomrNoteheadWithStem(HomrEllipseFromRaw(raw), notehead.stem, notehead.stemDirection))
    }
    return result
}

object HomrNoteDetection {
    /** combine_noteheads_with_stems: attach each notehead to an overlapping stem. */
    fun combineNoteheadsWithStems(
        noteheads: List<HomrEllipseBox>,
        stems: List<HomrRotatedBox>,
    ): List<HomrNoteheadWithStem> {
        val result = ArrayList<HomrNoteheadWithStem>()
        val sorted = noteheads.sortedBy { it.cy }
        val centersX = DoubleArray(stems.size) { stems[it].cx }
        val centersY = DoubleArray(stems.size) { stems[it].cy }
        val majorAxes = DoubleArray(stems.size) { maxOf(stems[it].width, stems[it].height) }
        for (notehead in sorted) {
            val thickened = notehead.makeBoxThicker(15)
            val qx = thickened.cx
            val qy = thickened.cy
            val limit = maxOf(thickened.width, thickened.height) + 1.0
            var found = false
            for (i in stems.indices) {
                val dx = centersX[i] - qx
                val dy = centersY[i] - qy
                if (kotlin.math.hypot(dx, dy) > majorAxes[i] + limit) continue
                val stem = stems[i]
                if (!stem.isOverlappingEllipse(thickened)) continue
                val isAbove = stem.cy < notehead.cy
                result.add(HomrNoteheadWithStem(notehead, stem, if (isAbove) HomrStemDirection.UP else HomrStemDirection.DOWN))
                found = true
                break
            }
            if (!found) result.add(HomrNoteheadWithStem(notehead, null, null))
        }
        return result
    }

    /** add_notes_to_staffs: attach noteheads to staffs, splitting clumps. */
    fun addNotesToStaffs(
        staffs: List<HomrStaff>,
        noteheads: List<HomrNoteheadWithStem>,
        noteheadPred: ByteArray,
        width: Int,
        height: Int,
    ): List<HomrNote> {
        val result = ArrayList<HomrNote>()
        for (staff in staffs) {
            for (chunk in noteheads) {
                if (!staff.isOnStaffZone(chunk.notehead)) continue
                val center = chunk.notehead.center
                val point = staff.getAt(center.x) ?: continue
                if (chunk.notehead.width < 0.5 * point.averageUnitSize || chunk.notehead.height < 0.5 * point.averageUnitSize) continue
                for (split in splitClumpsOfNoteheads(chunk, noteheadPred, width, height, staff)) {
                    val p2 = staff.getAt(center.x) ?: continue
                    val nh = split.notehead
                    if (nh.width < 0.5 * p2.averageUnitSize || nh.width > 3 * p2.averageUnitSize ||
                        nh.height < 0.5 * p2.averageUnitSize || nh.height > 2 * p2.averageUnitSize
                    ) continue
                    val nhBox = HomrRotatedBox(nh.cx, nh.cy, nh.width, nh.height, nh.angle)
                    val position = p2.findPositionInUnitSizes(nhBox)
                    val continuousPosition = p2.findContinuousPositionInUnitSizes(nhBox)
                    val note = HomrNote(
                        nh, position, split.stem, split.stemDirection, HomrPoint(nh.cx, nh.cy),
                        continuousPosition,
                    )
                    result.add(note)
                    staff.addSymbol(note)
                }
            }
        }
        return result
    }
}

object HomrBarLineDetection {
    /** prepare_bar_line_image: cv2.dilate with a 5x3 rectangle of ones. */
    fun prepareBarLineImage(image: ByteArray, width: Int, height: Int): ByteArray =
        HomrMorphology.dilate(image, width, height, HomrKernel.rectangle(3, 5))

    /** detect_bar_lines: keep candidates tall enough and not too wide. */
    fun detectBarLines(barLines: List<HomrRotatedBox>, unitSize: Double): List<HomrRotatedBox> =
        barLines.filter { it.height >= 3.0 * unitSize && it.width <= 2.0 * unitSize }

    /** add_bar_lines_to_staffs: attach lines spanning the staff to every staff they cross. */
    fun addBarLinesToStaffs(staffs: List<HomrStaff>, barLines: List<HomrRotatedBox>) {
        for (barLine in barLines) {
            val rect = HomrGeometry.rotatedRect(barLine.cx, barLine.cy, barLine.width, barLine.height, barLine.angle)
            val corners = HomrGeometry.boxPoints(rect)
            val x = corners.sumOf { it.x } / corners.size
            val top = corners.minOf { it.y }
            val bottom = corners.maxOf { it.y }
            for (staff in staffs) {
                val point = staff.getAt(x) ?: continue
                val unit = (point.y.last() - point.y.first()) / (point.y.size - 1)
                if (top <= point.y.first() + 0.5 * unit && bottom >= point.y.last() - 0.5 * unit) {
                    val middle = (point.y.first() + point.y.last()) / 2
                    staff.addSymbol(HomrBarLine(barLine, HomrPoint(x, middle)))
                }
            }
        }
    }
}
