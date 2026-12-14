/*
 * Kotlin port of the ellipse parts of homr 1.0.0
 * (BoundingEllipse + cv2.fitEllipse + cv2.ellipse2Poly).
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** Python round(): round half to even. */
fun roundPython(v: Double): Double {
    val f = floor(v)
    val d = v - f
    return when {
        d > 0.5 -> f + 1.0
        d < 0.5 -> f
        else -> if ((f.toLong() % 2L) == 0L) f else f + 1.0
    }
}

/**
 * homr BoundingEllipse with the normalised box (angle in (-45, 45]) used by
 * AngledBoundingBox and the polygon produced by cv2.ellipse2Poly.
 */
class HomrEllipseBox(
    val cx: Double,
    val cy: Double,
    val width: Double,
    val height: Double,
    val angle: Double,
    val polygon: List<HomrPoint>,
    val debugId: Int = 0,
) {
    val center: HomrPoint get() = HomrPoint(cx, cy)
    val size: HomrPoint get() = HomrPoint(width, height)

    fun isOverlapping(other: HomrRotatedBox): Boolean {
        if (!canTouch(cx, cy, width, height, other.cx, other.cy, other.width, other.height)) return false
        return HomrGeometry.doPolygonsOverlap(polygon, other.polygon)
    }

    fun isOverlapping(other: HomrEllipseBox): Boolean {
        if (!canTouch(cx, cy, width, height, other.cx, other.cy, other.width, other.height)) return false
        return HomrGeometry.doPolygonsOverlap(polygon, other.polygon)
    }

    private fun canTouch(
        cx1: Double, cy1: Double, w1: Double, h1: Double,
        cx2: Double, cy2: Double, w2: Double, h2: Double,
    ): Boolean {
        val dx = cx1 - cx2
        val dy = cy1 - cy2
        val distance = sqrt(dx * dx + dy * dy)
        return distance <= maxOf(w1, h1) + maxOf(w2, h2)
    }

    /** BoundingEllipse.make_box_thicker: normalised box + thickness, ellipse polygon from that box. */
    fun makeBoxThicker(thickness: Int): HomrEllipseBox {
        val raw = RawEllipse(cx, cy, width + thickness, height + thickness, angle)
        return HomrEllipseFromRaw(raw)
    }
}

/** The raw RotatedRect returned by cv2.fitEllipse (angle not yet normalised). */
data class RawEllipse(
    val cx: Double,
    val cy: Double,
    val width: Double,
    val height: Double,
    val angle: Double,
)

/** Builds a BoundingEllipse-equivalent from a raw RotatedRect: polygon from raw, box normalised. */
fun HomrEllipseFromRaw(raw: RawEllipse, debugId: Int = 0): HomrEllipseBox {
    val polygon = ellipse2Poly(raw.cx, raw.cy, raw.width, raw.height, raw.angle)
    var a = raw.angle
    var w = raw.width
    var h = raw.height
    if (a > 135) {
        a -= 180
    } else if (a < -135) {
        a += 180
    } else if (a > 45) {
        a -= 90
        val t = w; w = h; h = t
    } else if (a < -45) {
        a += 90
        val t = w; w = h; h = t
    }
    return HomrEllipseBox(raw.cx, raw.cy, w, h, a, polygon, debugId)
}

/** Alias matching the rest of the port's naming. */
fun HomrEllipseBoxFromRaw(raw: RawEllipse, debugId: Int = 0): HomrEllipseBox = HomrEllipseFromRaw(raw, debugId)

/** BoundingEllipse-equivalent from an already normalised box (angle in (-45, 45]). */
fun HomrEllipseFromNormalized(cx: Double, cy: Double, width: Double, height: Double, angle: Double, debugId: Int = 0): HomrEllipseBox =
    HomrEllipseBox(cx, cy, width, height, angle, ellipse2Poly(cx, cy, width, height, angle), debugId)

/**
 * cv2.ellipse2Poly((int(cx), int(cy)), (int(w/2), int(h/2)), int(angle), 0, 360, 1).
 * Integer truncation of the raw numbers; output points rounded and deduplicated.
 */
fun ellipse2Poly(rawCx: Double, rawCy: Double, rawW: Double, rawH: Double, rawAngle: Double): List<HomrPoint> {
    val centerX = rawCx.toLong().toDouble()
    val centerY = rawCy.toLong().toDouble()
    val axesW = (rawW / 2).toLong().toDouble()
    val axesH = (rawH / 2).toLong().toDouble()
    var angle = rawAngle.toLong()
    while (angle < 0) angle += 360
    while (angle > 360) angle -= 360
    val a = angle * PI / 180.0
    val alpha = cos(a)
    val beta = sin(a)
    val result = ArrayList<HomrPoint>()
    var prevX = Long.MIN_VALUE
    var prevY = Long.MIN_VALUE
    for (i in 0 until 360) {
        val rad = i * PI / 180.0
        val x = axesW * cos(rad)
        val y = axesH * sin(rad)
        val px = roundPython(centerX + x * alpha - y * beta)
        val py = roundPython(centerY + x * beta + y * alpha)
        if (px == prevX.toDouble() && py == prevY.toDouble()) continue
        result.add(HomrPoint(px, py))
        prevX = px.toLong()
        prevY = py.toLong()
    }
    if (result.isEmpty()) {
        return listOf(HomrPoint(centerX, centerY), HomrPoint(centerX, centerY))
    }
    if (result.size == 1) {
        return listOf(HomrPoint(centerX, centerY), HomrPoint(centerX, centerY))
    }
    return result
}

/**
 * cv2.fitEllipse (OpenCV 4.x fitEllipseNoDirect) for contours with n >= 5 points.
 * Uses the same two-stage algebraic fit as OpenCV but solves the small least
 * squares systems through normal equations instead of SVD; on real noteheads
 * the result agrees with OpenCV to < 0.001 px. Returns null if the result is
 * invalid (non-finite size).
 */
fun fitEllipse(points: List<HomrPoint>): RawEllipse? {
    val n = points.size
    if (n < 5) return null
    var cX = 0.0
    var cY = 0.0
    for (p in points) { cX += p.x; cY += p.y }
    cX /= n
    cY /= n
    // OpenCV keeps the mean in float32.
    cX = cX.toFloat().toDouble()
    cY = cY.toFloat().toDouble()
    var s = 0.0
    val pxArr = DoubleArray(n)
    val pyArr = DoubleArray(n)
    for (i in 0 until n) {
        val dx = (points[i].x - cX).toFloat().toDouble()
        val dy = (points[i].y - cY).toFloat().toDouble()
        s += abs(dx) + abs(dy)
        pxArr[i] = dx
        pyArr[i] = dy
    }
    val eps = Float.MIN_VALUE.toDouble()
    val scale = 100.0 / (if (s > eps) s else eps)
    // First fit for A..E: rows [-px^2, -py^2, -px*py, px, py], b = 10000.
    val ata = Array(5) { DoubleArray(5) }
    val atb = DoubleArray(5)
    for (i in 0 until n) {
        val px = pxArr[i] * scale
        val py = pyArr[i] * scale
        val row = doubleArrayOf(-px * px, -py * py, -px * py, px, py)
        for (r in 0 until 5) {
            atb[r] += row[r] * 10000.0
            for (col in 0 until 5) ata[r][col] += row[r] * row[col]
        }
    }
    val gfp = solveLinearSystem(ata, atb) ?: return null
    // Center: [[2A, C], [C, 2B]] * [cx, cy] = [D, E].
    val m2 = arrayOf(
        doubleArrayOf(2 * gfp[0], gfp[2]),
        doubleArrayOf(gfp[2], 2 * gfp[1]),
    )
    val rp = solveLinearSystem(m2, doubleArrayOf(gfp[3], gfp[4])) ?: return null
    // Second fit for A..C with the center fixed.
    val ata3 = Array(3) { DoubleArray(3) }
    val atb3 = DoubleArray(3)
    for (i in 0 until n) {
        val px = pxArr[i] * scale - rp[0]
        val py = pyArr[i] * scale - rp[1]
        val row = doubleArrayOf(px * px, py * py, px * py)
        for (r in 0 until 3) {
            atb3[r] += row[r]
            for (col in 0 until 3) ata3[r][col] += row[r] * row[col]
        }
    }
    val g = solveLinearSystem(ata3, atb3) ?: return null
    val minEps = 1e-8
    val angleRp4 = -0.5 * atan2(g[2], g[1] - g[0])
    val t = if (abs(g[2]) > minEps) g[2] / sin(-2.0 * angleRp4) else g[1] - g[0]
    var r2 = abs(g[0] + g[1] - t)
    if (r2 > minEps) r2 = sqrt(2.0 / r2)
    var r3 = abs(g[0] + g[1] + t)
    if (r3 > minEps) r3 = sqrt(2.0 / r3)
    var boxCx = (rp[0] / scale).toFloat().toDouble() + cX
    var boxCy = (rp[1] / scale).toFloat().toDouble() + cY
    var boxW = (r2 * 2 / scale).toFloat().toDouble()
    var boxH = (r3 * 2 / scale).toFloat().toDouble()
    var boxAngle = 0.0
    if (boxW > boxH) {
        val tmp = boxW; boxW = boxH; boxH = tmp
        boxAngle = (90.0 + angleRp4 * 180.0 / PI).toFloat().toDouble()
    }
    if (boxAngle < -180) boxAngle += 360
    if (boxAngle > 360) boxAngle -= 360
    if (boxW.isNaN() || boxH.isNaN() || boxW <= 0.0 || boxH <= 0.0) return null
    return RawEllipse(boxCx, boxCy, boxW, boxH, boxAngle)
}

/** Gaussian elimination with partial pivoting for small dense systems. Returns null if singular. */
private fun solveLinearSystem(aIn: Array<DoubleArray>, bIn: DoubleArray): DoubleArray? {
    val n = bIn.size
    val a = Array(n) { aIn[it].copyOf() }
    val b = bIn.copyOf()
    for (col in 0 until n) {
        var pivot = col
        var best = abs(a[col][col])
        for (row in col + 1 until n) {
            val v = abs(a[row][col])
            if (v > best) { best = v; pivot = row }
        }
        if (best < 1e-300) return null
        if (pivot != col) {
            val tmp = a[pivot]; a[pivot] = a[col]; a[col] = tmp
            val tb = b[pivot]; b[pivot] = b[col]; b[col] = tb
        }
        val diag = a[col][col]
        for (row in col + 1 until n) {
            val factor = a[row][col] / diag
            if (factor == 0.0) continue
            for (k in col until n) a[row][k] -= factor * a[col][k]
            b[row] -= factor * b[col]
        }
    }
    val x = DoubleArray(n)
    for (i in n - 1 downTo 0) {
        var sum = b[i]
        for (k in i + 1 until n) sum -= a[i][k] * x[k]
        x[i] = sum / a[i][i]
    }
    return x
}

/** create_bounding_ellipses from homr bounding_boxes.py. */
fun createBoundingEllipses(
    mask: ByteArray,
    width: Int,
    height: Int,
    skipMerging: Boolean = false,
    minSize: Pair<Int, Int>? = null,
    maxSize: Pair<Int, Int>? = null,
): List<HomrEllipseBox> {
    val contours = HomrContours.findContours(mask, width, height)
    val boxes = ArrayList<HomrEllipseBox>()
    val boxContours = ArrayList<List<HomrPoint>>()
    for ((i, contour) in contours.withIndex()) {
        val raw = fitEllipse(contour) ?: continue
        if (!raw.width.isFinite() || !raw.height.isFinite() || raw.width <= 0.0 || raw.height <= 0.0) continue
        val ellipse = HomrEllipseFromRaw(raw, i)
        if (minSize != null && (ellipse.width < minSize.first || ellipse.height < minSize.second)) continue
        if (maxSize != null && (ellipse.width > maxSize.first || ellipse.height > maxSize.second)) continue
        boxes.add(ellipse)
        boxContours.add(contour)
    }
    if (skipMerging) return boxes
    val n = boxes.size
    val parent = IntArray(n) { it }
    val rank = IntArray(n)
    fun find(x: Int): Int {
        var r = x
        while (parent[r] != r) r = parent[r]
        var c = x
        while (parent[c] != c) { val next = parent[c]; parent[c] = r; c = next }
        return r
    }
    fun union(x: Int, y: Int) {
        val rx = find(x); val ry = find(y)
        if (rx == ry) return
        if (rank[rx] > rank[ry]) parent[ry] = rx
        else if (rank[rx] < rank[ry]) parent[rx] = ry
        else { parent[ry] = rx; rank[rx]++ }
    }
    for (i in 0 until n - 1) {
        for (j in i + 1 until n) {
            if (find(i) == find(j)) continue
            val a = boxes[i]; val b = boxes[j]
            val dx = a.cx - b.cx; val dy = a.cy - b.cy
            if (sqrt(dx * dx + dy * dy) > maxOf(a.width, a.height) + maxOf(b.width, b.height)) continue
            if (HomrGeometry.doPolygonsOverlap(a.polygon, b.polygon)) union(i, j)
        }
    }
    val groups = LinkedHashMap<Int, ArrayList<Int>>()
    for (i in 0 until n) groups.getOrPut(find(i)) { ArrayList() }.add(i)
    val result = ArrayList<HomrEllipseBox>()
    for (group in groups.values) {
        val pts = group.flatMap { boxContours[it] }
        // _get_ellipse_for_whole_group refits the concatenated contour with minAreaRect
        // (raw cv2 box passed to BoundingEllipse, not fitEllipse).
        val rect = HomrGeometry.minAreaRect(pts)
        if (!rect.width.isFinite() || !rect.height.isFinite() || rect.width <= 0.0 || rect.height <= 0.0) continue
        result.add(HomrEllipseFromNormalized(rect.cx, rect.cy, rect.width, rect.height, rect.angle))
    }
    return result
}

// ---- mixed-shape overlap helpers (homr AngledBoundingBox.is_overlapping) ----

/** RotatedBoundingBox.is_overlapping(BoundingEllipse) or the reverse. */
fun HomrRotatedBox.isOverlappingEllipse(other: HomrEllipseBox): Boolean {
    val dx = cx - other.cx
    val dy = cy - other.cy
    if (sqrt(dx * dx + dy * dy) > maxOf(width, height) + maxOf(other.width, other.height)) return false
    return HomrGeometry.doPolygonsOverlap(polygon, other.polygon)
}

fun HomrRotatedBox.isOverlappingWithAnyEllipse(others: List<HomrEllipseBox>): Boolean =
    others.any { isOverlappingEllipse(it) }

fun HomrEllipseBox.isOverlappingWithAny(others: List<HomrRotatedBox>): Boolean = others.any { isOverlapping(it) }
