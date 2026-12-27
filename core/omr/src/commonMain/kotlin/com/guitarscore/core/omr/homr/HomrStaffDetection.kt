/*
 * Kotlin port of homr 1.0.0 staff_detection.py, find_peaks.py (via
 * HomrFindPeaks) and the Staff/StaffPoint part of model.py.
 *
 * Pipeline: make_lines_stronger -> staff fragments -> clef anchors ->
 * predicted anchors -> bar/rest anchors -> connect fragments into 5-line
 * systems -> merge split systems -> find clef-less systems -> resample onto a
 * 10 px x-grid -> edge/neighbour-page/unusual-anchor filters -> sort by y.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

/** Python-style round (ties to even). */
internal fun homrRound(x: Double): Int = round(x).toInt()

internal fun homrMean(values: List<Double>): Double {
    if (values.isEmpty()) return Double.NaN
    var s = 0.0
    for (v in values) s += v
    return s / values.size
}

internal fun homrMedian(values: List<Double>): Double {
    require(values.isNotEmpty()) { "median of empty list" }
    val s = values.sorted()
    val n = s.size
    return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
}

/** numpy std with ddof=0 (population). */
internal fun homrStd(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val m = homrMean(values)
    var s = 0.0
    for (v in values) s += (v - m) * (v - m)
    return sqrt(s / values.size)
}

/** homr make_lines_stronger: ellipse dilate + binary threshold (> 0.1 -> 1). */
fun homrMakeLinesStronger(mask: ByteArray, width: Int, height: Int, kernelWidth: Int, kernelHeight: Int): ByteArray {
    val kernel = HomrKernel.ellipse(kernelWidth, kernelHeight)
    val dilated = HomrMorphology.dilate(mask, width, height, kernel)
    val out = ByteArray(width * height)
    for (i in out.indices) {
        out[i] = if ((dilated[i].toInt() and 0xFF) > 0.1) 1 else 0
    }
    return out
}

/** homr prepare_staff_image: erode (5,3) then dilate (9,3) ellipse. */
fun homrPrepareStaffImage(mask: ByteArray, width: Int, height: Int): ByteArray {
    val eroded = HomrMorphology.erode(mask, width, height, HomrKernel.ellipse(5, 3))
    return HomrMorphology.dilate(eroded, width, height, HomrKernel.ellipse(9, 3))
}

/** A homr StaffLineSegment: a list of fragments, sorted by centre x. */
class HomrStaffLineSegment(fragmentsIn: List<HomrRotatedBox>) {
    val fragments: List<HomrRotatedBox> = fragmentsIn.sortedBy { it.cx }
    val minX: Double = this.fragments.minOf { it.cx - it.width / 2 }
    val maxX: Double = this.fragments.maxOf { it.cx + it.width / 2 }
    val minY: Double = this.fragments.minOf { it.cy - it.height / 2 }
    val maxY: Double = this.fragments.maxOf { it.cy + it.height / 2 }

    fun merge(other: HomrStaffLineSegment): HomrStaffLineSegment {
        val merged = ArrayList<HomrRotatedBox>()
        val known = HashSet<String>()
        for (f in fragments) if (known.add(f.key)) merged.add(f)
        for (f in other.fragments) if (known.add(f.key)) merged.add(f)
        return HomrStaffLineSegment(merged)
    }

    fun getAt(x: Double): HomrRotatedBox? {
        val tolerance = 10.0
        for (f in fragments) {
            if (x >= f.cx - f.width / 2 - tolerance && x <= f.cx + f.width / 2 + tolerance) return f
        }
        return null
    }

    fun isOverlapping(other: HomrStaffLineSegment): Boolean {
        for (a in fragments) for (b in other.fragments) if (a.isOverlapping(b)) return true
        return false
    }

    val keySet: Set<String> get() = fragments.mapTo(HashSet()) { it.key }

    override fun equals(other: Any?): Boolean =
        other is HomrStaffLineSegment && other.fragments.map { it.key }.toSet() == fragments.map { it.key }.toSet()

    override fun hashCode(): Int = fragments.map { it.key }.toSet().hashCode()

    override fun toString(): String = "StaffLineSegment(${fragments.size} fragments)"
}

/** A homr StaffAnchor: five staff lines plus the symbol that anchors them. */
class HomrStaffAnchor(val staffLines: List<HomrStaffLineSegment>, val symbol: HomrRotatedBox) {
    val unitSizes: List<Double>
    val averageUnitSize: Double
    val maxY: Double = staffLines.maxOf { it.maxY }
    val minY: Double = staffLines.minOf { it.minY }
    val zoneStart: Int
    val zoneStop: Int

    init {
        val yPositions = staffLines
            .map { it.fragments[0].getCenterExtrapolated(symbol.cx) }
            .sorted()
        unitSizes = (1 until yPositions.size).map { abs(yPositions[it] - yPositions[it - 1]) }
        averageUnitSize = if (unitSizes.isEmpty()) 0.0 else homrMean(unitSizes)
        zoneStart = (minY - 5.0 * averageUnitSize).toInt()
        zoneStop = (maxY + 5.0 * averageUnitSize).toInt()
    }
}

/** A homr RawStaff: five line segments + anchors + fitted rotated box. */
class HomrRawStaff(val staffId: Int, val lines: List<HomrStaffLineSegment>, val anchors: List<HomrStaffAnchor>) {
    val box: HomrRotatedBox = HomrGeometry.boxOf(lines.flatMap { line -> line.fragments.flatMap { it.points } })
    val minX: Double get() = box.cx - box.width / 2
    val maxX: Double get() = box.cx + box.width / 2
    val minY: Double get() = box.cy - box.height / 2
    val maxY: Double get() = box.cy + box.height / 2

    fun merge(other: HomrRawStaff): HomrRawStaff {
        val merged = lines.indices.map { other.lines[it].merge(lines[it]) }
        return HomrRawStaff(staffId, merged, anchors + other.anchors)
    }

    fun isOverlapping(other: HomrRawStaff): Boolean = box.isOverlapping(other.box)
}

private class HomrStaffDraft(val staffId: Int, val lines: List<HomrStaffLineSegment>, val anchors: List<HomrStaffAnchor>) {
    fun merge(other: HomrStaffDraft): HomrStaffDraft {
        val merged = lines.indices.map { other.lines[it].merge(lines[it]) }
        return HomrStaffDraft(staffId, merged, anchors + other.anchors)
    }
}

/** homr StaffPoint: x position + y of every staff line + angle. */
class HomrStaffPoint(val x: Double, yIn: List<Double>, val angle: Double) {
    val y: List<Double> = yIn
    val averageUnitSize: Double = run {
        if (y.size < 2) 0.0 else homrMean((1 until y.size).map { y[it] - y[it - 1] })
    }

    init {
        require(y.size % 5 == 0) { "A staff must consist of 5, 10, ... lines: ${y.size}" }
    }

    fun merge(other: HomrStaffPoint): HomrStaffPoint {
        require(abs(x - other.x) <= 1e-3) { "Can't merge points at different positions" }
        val merged = (y + other.y).sorted()
        return HomrStaffPoint(x, merged, (angle + other.angle) / 2)
    }

    fun findPositionInUnitSizes(box: HomrRotatedBox): Int {
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        for (i in y.indices) {
            val d = abs(y[i] - box.cy)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        val distance = y[bestIdx] - box.cy
        val distanceInUnitSizes = homrRound(2 * distance / averageUnitSize)
        return 2 * (y.size - bestIdx) + distanceInUnitSizes - 1
    }

    /** 连续位置（不取整，单位同 [findPositionInUnitSizes]）：第 42 批用于判断取整边界。 */
    fun findContinuousPositionInUnitSizes(box: HomrRotatedBox): Double {
        var bestIdx = 0
        var bestDist = Double.MAX_VALUE
        for (i in y.indices) {
            val d = abs(y[i] - box.cy)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        val distance = y[bestIdx] - box.cy
        return 2 * (y.size - bestIdx) + 2 * distance / averageUnitSize - 1
    }
}

/** homr Staff: the resampled grid of a five (or ten) line staff. */
class HomrStaff(val grid: List<HomrStaffPoint>) {
    init {
        require(grid.isNotEmpty()) { "Staff needs at least one grid point" }
    }

    val minX: Double = grid.first().x
    val maxX: Double = grid.last().x
    val minY: Double = grid.minOf { it.y.min() }
    val maxY: Double = grid.maxOf { it.y.max() }
    val averageUnitSize: Double = homrMedian(grid.map { it.averageUnitSize })
    val yTolerance: Double = 4 * averageUnitSize

    /** Symbols placed on this staff (barlines + detected noteheads). */
    val symbols: MutableList<HomrStaffSymbol> = ArrayList()
    var isGrandStaff: Boolean = false

    fun getAt(x: Double): HomrStaffPoint? {
        var closest = grid[0]
        var best = abs(grid[0].x - x)
        for (p in grid) {
            val d = abs(p.x - x)
            if (d < best) {
                best = d
                closest = p
            }
        }
        return if (abs(closest.x - x) > 50.0) null else closest
    }

    fun isOnStaffZone(item: HomrRotatedBox): Boolean {
        val point = getAt(item.cx) ?: return false
        if (item.cy > point.y.last() + yTolerance || item.cy < point.y.first() - yTolerance) return false
        return true
    }

    fun isOnStaffZone(item: HomrEllipseBox): Boolean {
        val point = getAt(item.cx) ?: return false
        if (item.cy > point.y.last() + yTolerance || item.cy < point.y.first() - yTolerance) return false
        return true
    }

    fun addSymbol(symbol: HomrStaffSymbol) { symbols.add(symbol) }

    fun getNotes(): List<HomrNote> = symbols.filterIsInstance<HomrNote>()

    /** homr Staff.merge: keeps x positions present in both grids, merges the line y values. */
    fun merge(other: HomrStaff): HomrStaff {
        val gridA = HashMap<Int, HomrStaffPoint>()
        for (p in grid) gridA[kotlin.math.round(p.x).toInt()] = p
        val gridB = HashMap<Int, HomrStaffPoint>()
        for (p in other.grid) gridB[kotlin.math.round(p.x).toInt()] = p
        val xs = gridA.keys.intersect(gridB.keys).sorted()
        val mergedGrid = xs.map { gridA[it]!!.merge(gridB[it]!!) }
        require(mergedGrid.isNotEmpty()) { "Staff.merge: grids have no x position in common" }
        val result = HomrStaff(mergedGrid)
        result.symbols.addAll(symbols)
        result.symbols.addAll(other.symbols)
        result.isGrandStaff = true
        return result
    }

    /** homr Staff.split: inverse of merge. */
    fun split(): Pair<HomrStaff, HomrStaff>? {
        val gridWithTen = grid.filter { it.y.size == 10 }
        if (gridWithTen.isEmpty()) return null
        val upper = HomrStaff(gridWithTen.map { HomrStaffPoint(it.x, it.y.take(5), it.angle) })
        val lower = HomrStaff(gridWithTen.map { HomrStaffPoint(it.x, it.y.drop(5), it.angle) })
        val boundary = homrMedian(gridWithTen.map { (it.y[4] + it.y[5]) / 2 })
        for (symbol in symbols) {
            if (symbol.center.y < boundary) upper.addSymbol(symbol) else lower.addSymbol(symbol)
        }
        return upper to lower
    }

    fun extendToXRange(minX: Int, maxX: Int): HomrStaff {
        val g = grid.toMutableList()
        if (minX >= 0 && minX < g[0].x) g.add(0, HomrStaffPoint(minX.toDouble(), g[0].y, g[0].angle))
        if (maxX >= 0 && maxX > g[g.size - 1].x) g.add(HomrStaffPoint(maxX.toDouble(), g[g.size - 1].y, g[g.size - 1].angle))
        return HomrStaff(g)
    }

    fun transformCoordinates(transform: (Double, Double) -> Pair<Double, Double>): HomrStaff {
        val newGrid = grid.map { p ->
            val xy = p.y.map { transform(p.x, it) }
            val avgX = xy.sumOf { it.first } / xy.size
            HomrStaffPoint(avgX, xy.map { it.second }, p.angle)
        }
        val copy = HomrStaff(newGrid)
        copy.symbols.addAll(symbols.map { it.transformed(transform) })
        copy.isGrandStaff = isGrandStaff
        return copy
    }
}

object HomrStaffDetection {
    const val STAFF_LINES = 5
    const val STAFF_LINE_SEGMENT_X_TOLERANCE = 10.0
    private val slicesAcrossPage = doubleArrayOf(0.2, 0.35, 0.5, 0.65, 0.8)

    /**
     * homr detect_staff. [image] is predictions.staff after make_lines_stronger
     * (0/1, width x height); [symbols] is the raw symbols mask (0/1) or null.
     */
    fun detectStaff(
        image: ByteArray,
        width: Int,
        height: Int,
        staffFragments: List<HomrRotatedBox>,
        clefsKeys: List<HomrRotatedBox>,
        likelyBarOrRestsLines: List<HomrRotatedBox>,
        symbols: ByteArray? = null,
    ): List<HomrStaff> {
        val clefAnchors = findStaffAnchors(staffFragments, clefsKeys, areClefs = true)
        var staffAnchors = ArrayList<HomrStaffAnchor>(clefAnchors)
        val possibleOtherClefs = predictOtherAnchorsFromClefs(clefAnchors, image, width, height)
        staffAnchors.addAll(findStaffAnchors(staffFragments, possibleOtherClefs, areClefs = true))
        staffAnchors.addAll(findStaffAnchors(staffFragments, likelyBarOrRestsLines, areClefs = false))
        staffAnchors = ArrayList(filterUnusualAnchors(staffAnchors))

        val withDuplicates = findRawStaffsByConnectingLineFragments(staffAnchors, staffFragments)
        var rawStaffs = removeDuplicateStaffs(withDuplicates)
        val ink = if (symbols == null) {
            image
        } else {
            ByteArray(image.size) { if ((image[it].toInt() and 0xFF) > 0 || (symbols[it].toInt() and 0xFF) > 0) 1 else 0 }
        }
        rawStaffs = mergeStaffsInSameRow(rawStaffs, ink, width, height)
        val staffsWithoutClef = findStaffsWithoutClef(rawStaffs, clefAnchors, staffFragments, image, width, height)
        val allRaw = rawStaffs + staffsWithoutClef

        var staffs = resampleStaffs(allRaw)
        staffs = filterEdgeOfVision(staffs, width, height)
        staffs = filterNeighborPage(staffs)
        staffs = sortStaffsTopToBottom(staffs)
        return staffs
    }

    // ---- line fragment connection ----

    fun connectStaffLines(staffLinesIn: List<HomrRotatedBox>, unitSize: Double): List<HomrStaffLineSegment> {
        val sorted = staffLinesIn.withIndex()
            .sortedWith(compareByDescending<IndexedValue<HomrRotatedBox>> { it.value.bottomLeft.x })
            .map { it.value }
        val result = ArrayList<ArrayList<HomrRotatedBox>>()
        var activeLinesToCheck = ArrayList<ArrayList<HomrRotatedBox>>()
        var lastCleanupAtX = 0.0
        val maxLineGap = 5.0 * unitSize
        for (current in sorted.asReversed()) {
            val x = current.bottomLeft.x
            if (x - lastCleanupAtX > maxLineGap) {
                activeLinesToCheck = ArrayList(
                    activeLinesToCheck.filter { x - it.last().bottomRight.x < maxLineGap },
                )
                lastCleanupAtX = x
            }
            val isShortLine = current.width < unitSize / 5.0
            if (isShortLine) continue
            var connected = false
            for (active in activeLinesToCheck) {
                if (active.last().isOverlappingExtrapolated(current, unitSize)) {
                    active.add(current)
                    connected = true
                }
            }
            if (!connected) {
                val newList = ArrayList<HomrRotatedBox>()
                newList.add(current)
                result.add(newList)
                activeLinesToCheck.add(newList)
            }
        }
        val sortedTopToBottom = result.sortedBy { it[0].cy }
        return sortedTopToBottom.map { HomrStaffLineSegment(it) }
    }

    private fun extrapolatedLineY(line: HomrStaffLineSegment, x: Double): Double {
        val fragment = line.getAt(x) ?: line.fragments[0]
        return fragment.getCenterExtrapolated(x)
    }

    fun areLinesCrossing(lines: List<HomrStaffLineSegment>): Boolean {
        for (i in lines.indices) {
            for (j in i + 1 until lines.size) {
                val overlapStart = max(lines[i].minX, lines[j].minX)
                val overlapStop = min(lines[i].maxX, lines[j].maxX)
                if (overlapStart >= overlapStop) continue
                val deltaStart =
                    extrapolatedLineY(lines[i], overlapStart) - extrapolatedLineY(lines[j], overlapStart)
                val deltaStop = extrapolatedLineY(lines[i], overlapStop) - extrapolatedLineY(lines[j], overlapStop)
                if (deltaStart == 0.0 || deltaStop == 0.0 || (deltaStart > 0) != (deltaStop > 0)) return true
            }
        }
        return false
    }

    fun areLinesParallel(lines: List<HomrStaffLineSegment>, unitSize: Double): Boolean {
        val allAngles = ArrayList<Double>()
        val allFragments = ArrayList<HomrRotatedBox>()
        for (line in lines) {
            for (fragment in line.fragments) {
                allAngles.add(fragment.angle)
                allFragments.add(fragment)
            }
        }
        if (allAngles.isEmpty()) return false
        val averageAngle = homrMean(allAngles)
        for (fragment in allFragments) {
            if (abs(fragment.angle - averageAngle) > 10 && fragment.width > 2 * unitSize) return false
        }
        return true
    }

    fun beginsOrEndsOnOneStaffLine(line: HomrRotatedBox, staffLines: List<HomrStaffLineSegment>, unitSize: Double): Boolean {
        for (staffLine in staffLines) {
            val fragment = staffLine.getAt(line.cx) ?: continue
            val staffY = fragment.getCenterExtrapolated(line.cx)
            if (abs(staffY - line.cy) < unitSize) return true
        }
        return false
    }

    fun findStaffAnchors(
        staffLines: List<HomrRotatedBox>,
        anchorSymbols: List<HomrRotatedBox>,
        areClefs: Boolean = false,
    ): List<HomrStaffAnchor> {
        val result = ArrayList<HomrStaffAnchor>()
        val touchFilter = HomrTouchFilter(staffLines)
        for (centerSymbol in anchorSymbols) {
            val adjacent = if (areClefs) {
                listOf(-10, 0, 10, 30, 60, 80).map { centerSymbol.moveToXHorizontalBy(it) }
            } else {
                listOf(-10, -5, 0, 5, 10).map { centerSymbol.moveToXHorizontalBy(it) }
            }
            for (symbol in adjacent) {
                val estimatedUnitSize = homrRound(symbol.height / 4.0)
                val thickenedBarLine = symbol.makeBoxTaller(estimatedUnitSize)
                val overlapping = touchFilter.candidates(thickenedBarLine)
                    .map { staffLines[it] }
                    .filter { it.isIntersecting(thickenedBarLine) }
                var connectedLines = connectStaffLines(overlapping, estimatedUnitSize.toDouble())
                if (connectedLines.size > STAFF_LINES) {
                    connectedLines = connectedLines.filter { (it.maxX - it.minX) > 2 * estimatedUnitSize }
                }
                if (connectedLines.size != STAFF_LINES) continue
                result.add(HomrStaffAnchor(connectedLines, symbol))
            }
        }
        return result
    }

    // ---- raw staff construction ----

    private fun getStaffForAnchor(anchor: HomrStaffAnchor, staffs: List<HomrStaffDraft>): HomrStaffDraft? {
        for (staff in staffs) {
            for ((i, anchorLine) in anchor.staffLines.withIndex()) {
                if (i >= staff.lines.size) continue
                val requirement = anchorLine.keySet
                if (staff.lines[i].keySet.containsAll(requirement)) return staff
            }
        }
        return null
    }

    fun findRawStaffsByConnectingLineFragments(
        anchors: List<HomrStaffAnchor>,
        staffFragments: List<HomrRotatedBox>,
    ): List<HomrRawStaff> {
        val staffs = ArrayList<HomrStaffDraft>()
        var staffId = 0
        for (anchor in anchors) {
            val existingStaff = getStaffForAnchor(anchor, staffs)
            val fragments = staffFragments.filter { it.cy >= anchor.zoneStart && it.cy <= anchor.zoneStop }
            val connected = connectStaffLines(fragments, anchor.averageUnitSize)
            val staffLines = ArrayList<HomrStaffLineSegment>()
            for (anchorLine in anchor.staffLines) {
                val requirement = anchorLine.keySet
                val matchingAnchor = connected.filter { it.keySet.containsAll(requirement) }
                if (matchingAnchor.size == 1) staffLines.add(matchingAnchor[0]) else staffLines.add(anchorLine)
            }
            if (existingStaff != null) {
                staffs.remove(existingStaff)
                staffs.add(existingStaff.merge(HomrStaffDraft(staffId, staffLines, listOf(anchor))))
            } else {
                staffs.add(HomrStaffDraft(staffId, staffLines, listOf(anchor)))
            }
            staffId++
        }
        return staffs.map { HomrRawStaff(it.staffId, it.lines, it.anchors) }
    }

    fun removeDuplicateStaffs(staffs: List<HomrRawStaff>): List<HomrRawStaff> {
        var result = ArrayList<HomrRawStaff>()
        for (staff in staffs) {
            val overlapping = result.filter { staff.isOverlapping(it) }
            if (overlapping.isEmpty()) {
                result.add(staff)
                continue
            }
            val staffDuplicates = 2
            if (overlapping.size >= staffDuplicates) continue
            if (overlapping[0].anchors.size < staff.anchors.size) {
                val removed = overlapping[0]
                result = ArrayList(result.filter { it !== removed })
                result.add(staff)
            }
        }
        return result
    }

    private fun gapHasInk(left: HomrRawStaff, right: HomrRawStaff, ink: ByteArray, width: Int, height: Int): Boolean {
        val x0 = max(left.maxX.toInt(), 0)
        val x1 = right.minX.toInt()
        val y0 = max(min(left.minY, right.minY).toInt(), 0)
        val y1 = max(left.maxY, right.maxY).toInt()
        if (x1 <= x0) return true
        val cx0 = x0.coerceIn(0, width)
        val cx1 = x1.coerceIn(0, width)
        val cy0 = y0.coerceIn(0, height)
        val cy1 = y1.coerceIn(0, height)
        if (cx1 <= cx0 || cy1 <= cy0) return false
        var columnsWithInk = 0
        for (x in cx0 until cx1) {
            var has = false
            for (y in cy0 until cy1) {
                if ((ink[y * width + x].toInt() and 0xFF) > 0) {
                    has = true
                    break
                }
            }
            if (has) columnsWithInk++
        }
        val total = cx1 - cx0
        return columnsWithInk.toDouble() / total >= 0.5
    }

    private fun continues(left: HomrRawStaff, right: HomrRawStaff): Boolean {
        val anchors = left.anchors + right.anchors
        val unitSize = homrMean(anchors.map { it.averageUnitSize })
        val gap = right.minX - left.maxX
        val maxGapInUnitSizes = 15.0
        if (unitSize <= 0 || gap < 0 || gap > maxGapInUnitSizes * unitSize) return false
        var linesWhichLineUp = 0
        for (i in left.lines.indices) {
            val leftLine = left.lines[i]
            val rightLine = right.lines[i]
            val leftEnd = leftLine.fragments.last()
            val rightStart = rightLine.fragments.first()
            val leftY = leftEnd.getCenterExtrapolated(leftLine.maxX)
            val rightY = rightStart.getCenterExtrapolated(rightLine.minX)
            if (abs(leftY - rightY) <= unitSize / 2) linesWhichLineUp++
        }
        return linesWhichLineUp >= STAFF_LINES - 1
    }

    fun mergeStaffsInSameRow(
        staffs: List<HomrRawStaff>,
        ink: ByteArray?,
        width: Int = 0,
        height: Int = 0,
    ): List<HomrRawStaff> {
        val result = ArrayList(staffs.sortedBy { it.minX })
        var i = 0
        while (i < result.size) {
            var right: HomrRawStaff? = null
            for (k in i + 1 until result.size) {
                val other = result[k]
                if (continues(result[i], other) &&
                    (ink == null || gapHasInk(result[i], other, ink, width, height))
                ) {
                    right = other
                    break
                }
            }
            if (right == null) {
                i++
                continue
            }
            val merged = result[i].merge(right)
            result.remove(right)
            result[i] = merged
        }
        return result
    }

    // ---- resampling ----

    private fun axisRange(start: Int, stop: Int, step: Int): List<Int> {
        if (step <= 0 || start >= stop) return emptyList()
        val out = ArrayList<Int>()
        var v = start
        while (v < stop) {
            out.add(v)
            v += step
        }
        return out
    }

    private fun resampleStaffSegment(
        anchor: HomrStaffAnchor,
        staff: HomrRawStaff,
        axisRange: List<Int>,
    ): List<HomrStaffPoint> {
        val anchorX = anchor.symbol.cx
        val lineFragments = anchor.staffLines.map { it.fragments[0] }
        val centers = lineFragments.map { it.getCenterExtrapolated(anchorX) }
        var previousPoint = HomrStaffPoint(
            anchorX,
            centers,
            homrMean(lineFragments.map { it.angle }),
        )
        val yielded = ArrayList<HomrStaffPoint>()
        for (x in axisRange) {
            val lines = staff.lines.map { it.getAt(x.toDouble()) }
            val axisCenter = lines.map { it?.getCenterExtrapolated(x.toDouble()) }.toMutableList()
            val centerValues = axisCenter.filterNotNull()
            if (centerValues.isEmpty()) continue
            val deltas = (1 until centerValues.size).map { centerValues[it] - centerValues[it - 1] }
            val nonParallel = deltas.map { it < 0.5 * anchor.averageUnitSize }
            for ((i, invalid) in nonParallel.withIndex()) {
                if (invalid) {
                    if (i < axisCenter.size) axisCenter[i] = null
                    if (i + 1 < axisCenter.size) axisCenter[i + 1] = null
                }
            }
            for (i in previousPoint.y.indices) {
                val centerValue = axisCenter.getOrNull(i)
                if (centerValue != null && abs(centerValue - previousPoint.y[i]) > 0.5 * anchor.averageUnitSize) {
                    axisCenter[i] = null
                }
            }
            var prevCenter = -1
            val order = (axisCenter.indices.toList()) + (axisCenter.indices.toList().asReversed())
            for (i in order) {
                if (axisCenter[i] != null) {
                    prevCenter = i
                } else if (prevCenter >= 0) {
                    val cv = axisCenter[prevCenter]
                    if (cv != null) axisCenter[i] = cv + anchor.averageUnitSize * (i - prevCenter)
                }
            }
            if (axisCenter.any { it == null }) continue
            val angles = lines.filterNotNull().map { it.angle }
            val angle = homrMean(angles)
            previousPoint = HomrStaffPoint(x.toDouble(), axisCenter.map { it!! }, angle)
            yielded.add(previousPoint)
        }
        return yielded
    }

    fun resampleStaff(staff: HomrRawStaff): HomrStaff {
        val anchorsLeftToRight = staff.anchors.sortedBy { it.symbol.cx }
        val staffDensity = 10
        fun roundToDensity(x: Double): Int = homrRound(x / staffDensity) * staffDensity
        val start = (kotlin.math.floor(staff.minX / staffDensity) * staffDensity).toInt()
        val stop = (kotlin.math.floor(staff.maxX / staffDensity) * staffDensity).toInt() + staffDensity
        val grid = ArrayList<HomrStaffPoint>()
        var x = start.toDouble()
        for ((i, anchor) in anchorsLeftToRight.withIndex()) {
            val toLeft = axisRange(roundToDensity(x), roundToDensity(anchor.symbol.cx), staffDensity)
            val rightStart: Int
            val rightStop: Int
            if (i < anchorsLeftToRight.size - 1) {
                rightStart = anchor.symbol.cx.toInt()
                rightStop = ((anchor.symbol.cx + anchorsLeftToRight[i + 1].symbol.cx) / 2).toInt()
            } else {
                rightStart = roundToDensity(anchor.symbol.cx)
                rightStop = roundToDensity(stop.toDouble())
            }
            val toRight = axisRange(rightStart, rightStop, staffDensity)
            x = rightStop.toDouble()
            val leftPoints = resampleStaffSegment(anchor, staff, toLeft.asReversed())
            grid.addAll(leftPoints.asReversed())
            grid.addAll(resampleStaffSegment(anchor, staff, toRight))
        }
        return HomrStaff(grid)
    }

    fun resampleStaffs(staffs: List<HomrRawStaff>): List<HomrStaff> = staffs.map { resampleStaff(it) }

    // ---- filters ----

    fun filterEdgeOfVision(staffs: List<HomrStaff>, imageWidth: Int, imageHeight: Int): List<HomrStaff> {
        if (staffs.isEmpty()) return staffs
        val usualWidth = homrMean(staffs.map { it.maxX - it.minX })
        val result = ArrayList<HomrStaff>()
        for (staff in staffs) {
            val beyondBottom = staff.maxY >= imageHeight
            val beyondTop = staff.minY < 0
            if (beyondBottom || beyondTop) continue
            val staffWidth = staff.maxX - staff.minX
            val shorterThanUsual = staffWidth < usualWidth / 2
            val beyondLeft = staff.minX < 0.01 * imageWidth
            val beyondRight = staff.maxX > 0.99 * imageWidth
            if ((beyondLeft || beyondRight) && shorterThanUsual) continue
            result.add(staff)
        }
        return result
    }

    private fun mainColumn(extents: List<Pair<Double, Double>>): Pair<Double, Double> {
        val longest = extents.maxOf { it.second - it.first }
        val longStaffs = extents.filter { it.second - it.first >= 0.75 * longest }
        return Pair(homrMedian(longStaffs.map { it.first }), homrMedian(longStaffs.map { it.second }))
    }

    private fun shareInColumn(left: Double, right: Double, column: Pair<Double, Double>): Double {
        val inside = min(right, column.second) - max(left, column.first)
        return if (right > left) inside / (right - left) else 0.0
    }

    private fun leftPage(staffs: List<HomrStaff>): List<HomrStaff> {
        val minStaffsPerPage = 2
        val unit = homrMedian(staffs.map { it.averageUnitSize })
        for (split in staffs.map { it.maxX }.distinct().sorted()) {
            val left = staffs.filter { it.maxX <= split }
            val right = staffs.filter { it.maxX > split }
            if (left.size < minStaffsPerPage || right.size < minStaffsPerPage) continue
            if (right.minOf { it.minX } - split < 2 * unit) continue
            val leftWidth = homrMedian(left.map { it.maxX - it.minX })
            val rightWidth = homrMedian(right.map { it.maxX - it.minX })
            if (leftWidth >= rightWidth / 2) return left
        }
        return staffs
    }

    fun filterNeighborPage(staffsIn: List<HomrStaff>): List<HomrStaff> {
        if (staffsIn.isEmpty()) return staffsIn
        val staffs = leftPage(staffsIn)
        val column = mainColumn(staffs.map { Pair(it.minX, it.maxX) })
        val minWidth = (column.second - column.first) / 2
        return staffs.filter {
            it.maxX - it.minX >= minWidth || shareInColumn(it.minX, it.maxX, column) >= 0.5
        }
    }

    fun sortStaffsTopToBottom(staffs: List<HomrStaff>): List<HomrStaff> = staffs.sortedBy { it.minY }

    fun filterUnusualAnchors(anchors: List<HomrStaffAnchor>): List<HomrStaffAnchor> {
        if (anchors.isEmpty()) return anchors
        val unitSizes = anchors.map { it.averageUnitSize }
        val avg = homrMean(unitSizes)
        val dev = homrStd(unitSizes)
        return anchors.filter { abs(it.averageUnitSize - avg) <= 3 * dev }
    }

    // ---- horizontal line search (used for clef-less staffs) ----

    private fun initZone(clefAnchors: List<HomrStaffAnchor>, imageWidth: Int): List<Pair<Int, Int>> {
        fun makeRange(start: Double, stop: Double): Pair<Int, Int> =
            Pair(max(start.toInt(), 0), min(stop.toInt(), imageWidth))
        val marginRight = 10
        val ranges = clefAnchors.map {
            makeRange(it.symbol.bottomLeft.x, it.symbol.topRight.x + marginRight)
        }.sortedBy { it.first }
        val result = ArrayList<Pair<Int, Int>>()
        for ((i, r) in ranges.withIndex()) {
            if (i == 0) {
                result.add(r)
            } else {
                val last = result.last()
                if (r.first < last.second) {
                    result[result.size - 1] = Pair(last.first, r.second)
                } else {
                    result.add(r)
                }
            }
        }
        return result
    }

    fun findHorizontalLines(
        image: ByteArray,
        width: Int,
        height: Int,
        west: Int,
        east: Int,
        unitSize: Double,
        lineThreshold: Double = 0.0,
    ): List<List<Int>> {
        val zoneWidth = east - west
        if (zoneWidth <= 0) return emptyList()
        val counts = IntArray(height + 2)
        for (y in 0 until height) {
            var c = 0
            val row = y * width
            for (x in west until east) {
                if ((image[row + x].toInt() and 0xFF) > 0) c++
            }
            counts[y + 1] = c and 0xFFFF
        }
        val values = DoubleArray(counts.size) { counts[it].toDouble() }
        val std = homrStd(values.toList())
        if (std == 0.0) return emptyList()
        val mean = homrMean(values.toList())
        val norm = DoubleArray(values.size) { (values[it] - mean) / std }
        val peaks = HomrFindPeaks.findPeaks(
            norm,
            height = lineThreshold,
            distance = 0.7 * unitSize,
            prominence = 1.0,
        )
        val centersIn = peaks.map { it - 1 }
        if (centersIn.size < STAFF_LINES) return emptyList()
        val normInner = DoubleArray(centersIn.size) { 0.0 }
        // filter_line_peaks uses norm[peaks] with peaks after the -1 shift, i.e.
        // the original norm without the padded ends.
        for (i in centersIn.indices) normInner[i] = norm[centersIn[i] + 1]
        val groups = filterLinePeaks(centersIn, normInner)
        val grouped = LinkedHashMap<Int, ArrayList<Int>>()
        for (i in centersIn.indices) {
            val g = groups[i]
            grouped.getOrPut(g) { ArrayList() }.add(centersIn[i])
        }
        val completeGroups = ArrayList<List<Int>>()
        for (g in grouped.values) {
            if (g.size == STAFF_LINES) completeGroups.add(g.sorted())
        }
        return completeGroups
    }

    private fun filterLinePeaks(peaks: List<Int>, norm: DoubleArray, maxGapRatio: Double = 1.5): List<Int> {
        val count = peaks.size
        val gaps = (1 until count).map { peaks[it] - peaks[it - 1] }.sorted()
        val take = max(5, homrRound(count * 0.2))
        val approxUnit = if (gaps.isEmpty()) Double.NaN else homrMean(gaps.take(take).map { it.toDouble() })
        val maxGap = approxUnit * maxGapRatio
        val extPeaks = listOf(peaks[0] - maxGap - 1) + peaks.map { it.toDouble() }
        val groups = ArrayList<Int>()
        var group = -1
        for (i in 1 until extPeaks.size) {
            if (extPeaks[i] - extPeaks[i - 1] > maxGap) group++
            groups.add(group)
        }
        groups.add(groups.last() + 1)
        // Groups are returned for the original peaks: drop the trailing sentinel.
        return groups.subList(0, groups.size - 1)
    }

    private fun findFiveLineGroups(
        image: ByteArray,
        width: Int,
        height: Int,
        zones: List<Pair<Int, Int>>,
        unitSize: Double,
    ): List<HomrRotatedBox> {
        val result = ArrayList<HomrRotatedBox>()
        for (zone in zones) {
            val west = zone.first
            val east = zone.second
            if (east <= west) continue
            val lineGroups = findHorizontalLines(image, width, height, west, east, unitSize)
            for (group in lineGroups) {
                val minY = group.first()
                val maxY = group.last()
                val centerY = (minY + maxY) / 2.0
                val centerX = zone.first + (zone.second - zone.first) / 2.0
                result.add(
                    HomrRotatedBox(
                        centerX.toInt().toDouble(),
                        centerY.toInt().toDouble(),
                        (zone.second - zone.first).toDouble(),
                        (maxY - minY).toInt().toDouble(),
                        0.0,
                    ),
                )
            }
        }
        return result
    }

    fun predictOtherAnchorsFromClefs(
        clefAnchors: List<HomrStaffAnchor>,
        image: ByteArray,
        width: Int,
        height: Int,
    ): List<HomrRotatedBox> {
        if (clefAnchors.isEmpty()) return emptyList()
        val averageUnitSize = homrMean(clefAnchors.map { it.averageUnitSize })
        val anchorSymbols = clefAnchors.map { it.symbol }
        val clefZones = initZone(clefAnchors, width)
        val result = findFiveLineGroups(image, width, height, clefZones, averageUnitSize)
        return result.filter { !it.isOverlappingWithAny(anchorSymbols) }
    }

    fun findStaffsWithoutClef(
        rawStaffs: List<HomrRawStaff>,
        clefAnchors: List<HomrStaffAnchor>,
        staffFragments: List<HomrRotatedBox>,
        image: ByteArray,
        width: Int,
        height: Int,
    ): List<HomrRawStaff> {
        if (rawStaffs.isEmpty() || clefAnchors.isEmpty()) return emptyList()
        val unitSize = homrMean(clefAnchors.map { it.averageUnitSize })
        val sliceWidth = max(10, (2 * unitSize).toInt())
        val zones = slicesAcrossPage.map { f ->
            val start = (f * width).toInt()
            Pair(start, min(width, start + sliceWidth))
        }
        val boxes = findFiveLineGroups(image, width, height, zones, unitSize)
            .filter { box -> rawStaffs.none { box.isOverlapping(it.box) } }
        val anchors = filterUnusualAnchors(findStaffAnchors(staffFragments, boxes, areClefs = true))
        val candidates = removeDuplicateStaffs(findRawStaffsByConnectingLineFragments(anchors, staffFragments))
        val column = mainColumn(rawStaffs.map { Pair(it.minX, it.maxX) })
        val minWidth = (column.second - column.first) / 2
        return candidates.filter { c ->
            c.maxX - c.minX >= minWidth &&
                shareInColumn(c.minX, c.maxX, column) >= 0.9 &&
                rawStaffs.none { c.isOverlapping(it) }
        }
    }

    // ---- wide fragment splitting / unit size fallback ----

    fun breakWideFragments(fragments: List<HomrRotatedBox>, limit: Int = 100): List<HomrRotatedBox> {
        val result = ArrayList<HomrRotatedBox>()
        for (fragment in fragments) {
            var remaining = fragment
            while (remaining.width > limit) {
                val minX = remaining.points.minOfOrNull { it.x } ?: break
                val left = remaining.points.filter { it.x < minX + limit }.sortedBy { it.x }
                val right = remaining.points.filter { it.x >= minX + limit }.sortedBy { it.x }
                if (left.isEmpty() || right.isEmpty()) break
                val newLeft = ArrayList(left)
                val newRight = ArrayList(right)
                newLeft.add(right[0])
                newRight.add(newLeft.last())
                result.add(HomrGeometry.boxOf(newLeft, remaining.debugId))
                remaining = HomrGeometry.boxOf(newRight, remaining.debugId)
            }
            result.add(remaining)
        }
        return result
    }

    fun estimateUnitSizeFromClefs(
        staffFragments: List<HomrRotatedBox>,
        clefsKeys: List<HomrRotatedBox>,
    ): Double? {
        val anchors = findStaffAnchors(staffFragments, clefsKeys, areClefs = true)
        if (anchors.isEmpty()) return null
        return homrMedian(anchors.map { it.averageUnitSize })
    }
}
